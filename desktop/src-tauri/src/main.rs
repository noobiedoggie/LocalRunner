#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

//! The native side of LocalRunner for PCs: starts the llama.cpp server, downloads models, and does the PC work
//! the AI asks for (commands, files, web). The UI decides what needs the user's OK before calling these.

mod download;

use serde::Serialize;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::io::{BufRead, BufReader, Read};
use std::path::PathBuf;
use std::process::{Child, Command, Stdio};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use tauri::{AppHandle, Manager, RunEvent, State};
use tauri_plugin_opener::OpenerExt;

#[derive(Default)]
struct Engine {
    child: Option<Child>,
    log: Arc<Mutex<Vec<String>>>,
}

#[derive(Default)]
struct AppState {
    engine: Mutex<Engine>,
    downloads: download::Downloads,
    painting: Mutex<Option<Child>>,
}

#[cfg(windows)]
fn hide(cmd: &mut Command) {
    use std::os::windows::process::CommandExt;
    cmd.creation_flags(0x0800_0000); // CREATE_NO_WINDOW: no console flashes up
}
#[cfg(not(windows))]
fn hide(_: &mut Command) {}

fn err<E: std::fmt::Display>(e: E) -> String {
    e.to_string()
}

fn models_dir(app: &AppHandle) -> Result<PathBuf, String> {
    Ok(app.path().app_local_data_dir().map_err(err)?.join("models"))
}

#[tauri::command]
fn sys_info(app: AppHandle) -> Result<Value, String> {
    let mut s = sysinfo::System::new();
    s.refresh_memory();
    let models = models_dir(&app)?;
    std::fs::create_dir_all(&models).map_err(err)?;
    // free space on the disk that holds the models folder: the longest mount point that prefixes it
    let disks = sysinfo::Disks::new_with_refreshed_list();
    let free = disks.list().iter()
        .filter(|d| models.starts_with(d.mount_point()))
        .max_by_key(|d| d.mount_point().as_os_str().len())
        .map(|d| d.available_space()).unwrap_or(0);
    let p = app.path();
    Ok(json!({
        "ram": s.total_memory(),
        "free": free,
        "os": sysinfo::System::long_os_version().unwrap_or_default(),
        "windows": cfg!(windows),
        "models": models,
        "data": p.app_data_dir().map_err(err)?,
        "home": p.home_dir().map_err(err)?,
        "docs": p.document_dir().map_err(err)?.join("LocalRunner"),
        "cpus": std::thread::available_parallelism().map(|n| n.get()).unwrap_or(4),
    }))
}

#[tauri::command]
fn engine_start(app: AppHandle, st: State<AppState>, model: String, ctx: u32) -> Result<Value, String> {
    let mut e = st.engine.lock().unwrap();
    if let Some(mut c) = e.child.take() {
        let _ = c.kill();
        let _ = c.wait();
    }
    let dir = app.path().resource_dir().map_err(err)?.join("llama");
    let exe = dir.join(if cfg!(windows) { "llama-server.exe" } else { "llama-server" });
    let port = std::net::TcpListener::bind("127.0.0.1:0").and_then(|l| l.local_addr()).map_err(err)?.port();
    let key = format!("{:x}{:x}", rand_u64(), rand_u64());
    let mut cmd = Command::new(&exe);
    // --fit (on by default) puts as much as fits on the GPU and keeps the rest, e.g. MoE experts, on the CPU
    cmd.current_dir(&dir)
        .args(["-m", &model, "-c", &ctx.to_string(), "-np", "1", "--host", "127.0.0.1", "--port", &port.to_string()])
        .args(["--api-key", &key, "--cors-origins", "http://tauri.localhost,tauri://localhost", "--no-webui"])
        .stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::piped());
    hide(&mut cmd);
    let mut child = cmd.spawn().map_err(|e| format!("Couldn't start the AI engine ({}): {e}", exe.display()))?;
    let log = Arc::new(Mutex::new(Vec::new()));
    let sink = log.clone();
    let stderr = child.stderr.take().unwrap();
    std::thread::spawn(move || {
        for line in BufReader::new(stderr).lines().map_while(Result::ok) {
            let mut l = sink.lock().unwrap();
            l.push(line);
            if l.len() > 300 {
                l.remove(0);
            }
        }
    });
    e.child = Some(child);
    e.log = log;
    Ok(json!({ "port": port, "key": key }))
}

/// Whether the engine still runs, and its last log lines (shown when it fails to start).
#[tauri::command]
fn engine_status(st: State<AppState>) -> Value {
    let mut e = st.engine.lock().unwrap();
    let running = e.child.as_mut().map(|c| matches!(c.try_wait(), Ok(None))).unwrap_or(false);
    let log = e.log.lock().unwrap();
    json!({ "running": running, "log": log[log.len().saturating_sub(12)..].join("\n") })
}

fn rand_u64() -> u64 {
    use std::hash::{BuildHasher, Hasher};
    let mut h = std::collections::hash_map::RandomState::new().build_hasher();
    h.write_u128(std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap_or_default().as_nanos());
    h.finish()
}

#[tauri::command]
fn download(app: AppHandle, st: State<AppState>, url: String, name: String) -> Result<(), String> {
    st.downloads.start(url, models_dir(&app)?.join(name));
    Ok(())
}

#[tauri::command]
fn download_stop(app: AppHandle, st: State<AppState>, name: String) -> Result<(), String> {
    st.downloads.stop(&models_dir(&app)?.join(name));
    Ok(())
}

#[tauri::command]
fn downloads(st: State<AppState>) -> HashMap<String, download::Status> {
    st.downloads.status()
}

#[derive(Serialize)]
struct Ran {
    code: Option<i32>,
    output: String,
    timed_out: bool,
}

/// Draws a picture with the bundled stable-diffusion.cpp CLI (resources/sd). [args] name the model files,
/// prompt and size; the PNG goes to [out]. Returns its size in bytes, or the engine's last log lines.
#[tauri::command]
async fn paint(app: AppHandle, args: Vec<String>, out: String) -> Result<u64, String> {
    let exe = app.path().resource_dir().map_err(err)?.join("sd").join(if cfg!(windows) { "sd-cli.exe" } else { "sd-cli" });
    tauri::async_runtime::spawn_blocking(move || {
        if let Some(d) = std::path::Path::new(&out).parent() {
            std::fs::create_dir_all(d).map_err(err)?;
        }
        let mut cmd = Command::new(&exe);
        cmd.args(&args).arg("-o").arg(&out).stdin(Stdio::null()).stdout(Stdio::piped()).stderr(Stdio::piped());
        hide(&mut cmd);
        let mut child = cmd.spawn().map_err(|e| format!("The picture engine couldn't start: {e}"))?;
        let pipes = [read_all(child.stderr.take()), read_all(child.stdout.take())];
        let slot = &app.state::<AppState>().painting;
        // shortcut: a Stop in the instant before this line is missed and the picture finishes; fine for a button press.
        *slot.lock().unwrap() = Some(child);
        let status = wait_slot(slot);
        let log = pipes.map(|t| t.join().unwrap_or_default()).join("\n");
        match (status, std::fs::metadata(&out)) {
            (None, _) => Err("Stopped by the user.".into()),
            (Some(s), Ok(m)) if s.success() => Ok(m.len()),
            _ => {
                let tail: Vec<&str> = log.lines().filter(|l| !l.trim().is_empty() && !l.contains('|')).collect();
                Err(tail[tail.len().saturating_sub(6)..].join("\n"))
            }
        }
    }).await.map_err(err)?
}

fn read_all<R: Read + Send + 'static>(r: Option<R>) -> std::thread::JoinHandle<String> {
    std::thread::spawn(move || {
        let mut b = Vec::new();
        if let Some(mut r) = r {
            let _ = r.read_to_end(&mut b);
        }
        String::from_utf8_lossy(&b).into_owned()
    })
}

/// Waits for the process in [slot] to end; None if [paint_stop] took it out first.
fn wait_slot(slot: &Mutex<Option<Child>>) -> Option<std::process::ExitStatus> {
    loop {
        {
            let mut g = slot.lock().unwrap();
            match g.as_mut()?.try_wait() {
                Ok(None) => {}
                r => {
                    g.take();
                    return r.ok().flatten();
                }
            }
        }
        std::thread::sleep(Duration::from_millis(200));
    }
}

/// Stop in the chat: kills a picture being drawn.
#[tauri::command]
fn paint_stop(state: State<AppState>) {
    kill(&state.painting);
}

fn kill(slot: &Mutex<Option<Child>>) {
    if let Some(mut c) = slot.lock().unwrap().take() {
        let _ = c.kill();
        let _ = c.wait();
    }
}

/// Runs a command in PowerShell (Windows) or sh, with stdout and stderr together, killed after [timeout] seconds.
#[tauri::command]
async fn run_command(command: String, cwd: Option<String>, timeout: Option<u64>) -> Result<Ran, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let mut cmd = if cfg!(windows) {
            let mut c = Command::new("powershell.exe");
            c.args(["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command"])
                .arg(format!("[Console]::OutputEncoding=[Text.Encoding]::UTF8; $ProgressPreference='SilentlyContinue'; & {{\n{command}\n}} 2>&1 | Out-String -Width 200"));
            c
        } else {
            let mut c = Command::new("sh");
            c.arg("-c").arg(format!("{command} 2>&1"));
            c
        };
        if let Some(d) = cwd.filter(|d| !d.trim().is_empty()) {
            cmd.current_dir(d);
        }
        cmd.stdin(Stdio::null()).stdout(Stdio::piped()).stderr(Stdio::piped());
        hide(&mut cmd);
        let mut child = cmd.spawn().map_err(err)?;
        let mut out = child.stdout.take().unwrap();
        let mut errs = child.stderr.take().unwrap();
        let reader = std::thread::spawn(move || {
            let mut b = Vec::new();
            let _ = out.read_to_end(&mut b);
            b
        });
        // syntax errors come out of the shell itself, on stderr
        let err_reader = std::thread::spawn(move || {
            let mut b = Vec::new();
            let _ = errs.read_to_end(&mut b);
            b
        });
        let start = Instant::now();
        let limit = Duration::from_secs(timeout.unwrap_or(120).clamp(1, 3600));
        let mut timed_out = false;
        let status = loop {
            if let Some(s) = child.try_wait().map_err(err)? {
                break Some(s);
            }
            if start.elapsed() > limit {
                let _ = child.kill();
                timed_out = true;
                break child.wait().ok();
            }
            std::thread::sleep(Duration::from_millis(50));
        };
        let mut bytes = reader.join().unwrap_or_default();
        bytes.extend(err_reader.join().unwrap_or_default());
        Ok(Ran { code: status.and_then(|s| s.code()), output: String::from_utf8_lossy(&bytes).into_owned(), timed_out })
    }).await.map_err(err)?
}

#[tauri::command]
fn read_file(path: String, max: Option<u64>) -> Result<String, String> {
    let mut b = Vec::new();
    std::fs::File::open(&path).map_err(err)?.take(max.unwrap_or(400_000)).read_to_end(&mut b).map_err(err)?;
    Ok(String::from_utf8_lossy(&b).into_owned())
}

#[tauri::command]
fn write_file(path: String, content: String) -> Result<u64, String> {
    let p = PathBuf::from(&path);
    if let Some(d) = p.parent() {
        std::fs::create_dir_all(d).map_err(err)?;
    }
    std::fs::write(&p, content.as_bytes()).map_err(err)?;
    Ok(content.len() as u64)
}

#[tauri::command]
fn delete_file(path: String) -> Result<(), String> {
    match std::fs::remove_file(&path) {
        Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(err(e)),
        _ => Ok(()),
    }
}

#[tauri::command]
fn list_dir(path: String) -> Result<Vec<Value>, String> {
    let mut v: Vec<Value> = std::fs::read_dir(&path).map_err(err)?.filter_map(Result::ok).map(|e| {
        let m = e.metadata().ok();
        json!({
            "name": e.file_name().to_string_lossy(),
            "dir": m.as_ref().map(|m| m.is_dir()).unwrap_or(false),
            "size": m.as_ref().map(|m| m.len()).unwrap_or(0),
            "modified": m.and_then(|m| m.modified().ok()).and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok()).map(|d| d.as_secs()).unwrap_or(0),
        })
    }).collect();
    v.sort_by_key(|e| (!e["dir"].as_bool().unwrap_or(false), e["name"].as_str().unwrap_or("").to_lowercase()));
    Ok(v)
}

#[tauri::command]
fn file_sizes(paths: Vec<String>) -> Vec<Option<u64>> {
    paths.iter().map(|p| std::fs::metadata(p).ok().map(|m| m.len())).collect()
}

#[derive(Serialize)]
struct Resp {
    status: u16,
    headers: HashMap<String, String>,
    body: String,
}

/// HTTP for web search, page reading and MCP servers (no browser CORS rules here). Bodies stop at 3 MB.
#[tauri::command]
async fn http(method: String, url: String, headers: Option<HashMap<String, String>>, body: Option<String>) -> Result<Resp, String> {
    let c = reqwest::Client::builder()
        .timeout(Duration::from_secs(90))
        .user_agent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36")
        .build().map_err(err)?;
    let mut r = c.request(method.parse().map_err(err)?, &url);
    for (k, v) in headers.unwrap_or_default() {
        r = r.header(k, v);
    }
    if let Some(b) = body {
        r = r.body(b);
    }
    let mut res = r.send().await.map_err(err)?;
    let status = res.status().as_u16();
    let headers = res.headers().iter().map(|(k, v)| (k.to_string(), v.to_str().unwrap_or("").to_string())).collect();
    let mut b = Vec::new();
    while let Some(chunk) = res.chunk().await.map_err(err)? {
        b.extend_from_slice(&chunk);
        if b.len() > 3_000_000 {
            break;
        }
    }
    Ok(Resp { status, headers, body: String::from_utf8_lossy(&b).into_owned() })
}

/// The skills shipped with the app (the same Markdown files as the phone app).
#[tauri::command]
fn skills(app: AppHandle) -> Result<Vec<String>, String> {
    let dir = app.path().resource_dir().map_err(err)?.join("skills");
    let mut files: Vec<PathBuf> = std::fs::read_dir(dir).map_err(err)?.filter_map(Result::ok).map(|e| e.path())
        .filter(|p| p.extension().map(|x| x == "md").unwrap_or(false)).collect();
    files.sort();
    Ok(files.iter().filter_map(|p| std::fs::read_to_string(p).ok()).collect())
}

/// Opens a file, folder or link with its default app; [reveal] shows it in Explorer instead.
#[tauri::command]
fn open(app: AppHandle, target: String, reveal: Option<bool>) -> Result<(), String> {
    let o = app.opener();
    if target.starts_with("http://") || target.starts_with("https://") || target.starts_with("mailto:") {
        o.open_url(target, None::<&str>).map_err(err)
    } else if reveal.unwrap_or(false) {
        o.reveal_item_in_dir(target).map_err(err)
    } else {
        o.open_path(target, None::<&str>).map_err(err)
    }
}

fn main() {
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .manage(AppState::default())
        .invoke_handler(tauri::generate_handler![
            sys_info, engine_start, engine_status, download, download_stop, downloads, run_command,
            read_file, write_file, delete_file, list_dir, file_sizes, http, skills, open, paint, paint_stop
        ])
        .build(tauri::generate_context!())
        .expect("error while starting LocalRunner");
    app.run(|app, ev| {
        if let RunEvent::Exit = ev {
            let st = app.state::<AppState>();
            if let Some(mut c) = st.engine.lock().unwrap().child.take() {
                let _ = c.kill();
            }
            kill(&st.painting);
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stop_ends_the_wait() {
        let slot = Arc::new(Mutex::new(Some(Command::new("sleep").arg("30").spawn().unwrap())));
        let s2 = slot.clone();
        std::thread::spawn(move || {
            std::thread::sleep(Duration::from_millis(300));
            kill(&s2);
        });
        let t = Instant::now();
        assert!(wait_slot(&slot).is_none());
        assert!(t.elapsed() < Duration::from_secs(5));

        *slot.lock().unwrap() = Some(Command::new("true").spawn().unwrap());
        assert!(wait_slot(&slot).unwrap().success());
        assert!(slot.lock().unwrap().is_none());
    }
}
