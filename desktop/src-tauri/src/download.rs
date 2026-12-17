//! Downloads a file over several connections at once, one 16 MB range each, like a download accelerator:
//! one connection is often capped far below the line speed. Data goes to "<dest>.part" and a one-byte-per-chunk
//! map "<dest>.map", so a stopped or failed download resumes where it was.

use serde::Serialize;
use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

const CHUNK: u64 = 16 << 20;
const CONNS: usize = 6;

#[derive(Default)]
pub struct Job {
    pub got: AtomicU64,
    pub total: AtomicU64,
    pub stop: AtomicBool,
    pub done: AtomicBool,
    pub error: Mutex<Option<String>>,
}

#[derive(Serialize)]
pub struct Status {
    got: u64,
    total: u64,
    done: bool,
    error: Option<String>,
}

#[derive(Default)]
pub struct Downloads(Mutex<HashMap<String, Arc<Job>>>);

impl Downloads {
    /// Starts (or resumes) [url] into [dest] unless it is already running.
    pub fn start(&self, url: String, dest: PathBuf) {
        let key = dest.to_string_lossy().to_string();
        let mut all = self.0.lock().unwrap();
        if let Some(j) = all.get(&key) {
            if !j.done.load(Ordering::Relaxed) && j.error.lock().unwrap().is_none() && !j.stop.load(Ordering::Relaxed) {
                return;
            }
        }
        let job = Arc::new(Job::default());
        all.insert(key, job.clone());
        std::thread::spawn(move || match run(&job, &url, &dest) {
            Ok(true) => job.done.store(true, Ordering::Relaxed),
            Ok(false) => {}
            Err(e) => *job.error.lock().unwrap() = Some(e),
        });
    }

    pub fn stop(&self, dest: &Path) {
        if let Some(j) = self.0.lock().unwrap().remove(&dest.to_string_lossy().to_string()) {
            j.stop.store(true, Ordering::Relaxed);
        }
    }

    pub fn status(&self) -> HashMap<String, Status> {
        self.0.lock().unwrap().iter().map(|(k, j)| {
            (k.clone(), Status {
                got: j.got.load(Ordering::Relaxed),
                total: j.total.load(Ordering::Relaxed),
                done: j.done.load(Ordering::Relaxed),
                error: j.error.lock().unwrap().clone(),
            })
        }).collect()
    }
}

fn client() -> reqwest::blocking::Client {
    reqwest::blocking::Client::builder()
        .connect_timeout(Duration::from_secs(20))
        .timeout(Duration::from_secs(900))
        .user_agent("LocalRunner")
        .build()
        .unwrap()
}

/// File size and the CDN address the link redirects to (signed links expire, so this runs again on 401/403).
fn probe(c: &reqwest::blocking::Client, url: &str) -> Result<(String, u64), String> {
    let r = c.get(url).header("Range", "bytes=0-0").send().map_err(|e| e.to_string())?;
    if r.status().as_u16() != 206 {
        return Err(format!("Download server said {}", r.status()));
    }
    let total = r.headers().get("content-range").and_then(|v| v.to_str().ok())
        .and_then(|v| v.rsplit('/').next()).and_then(|v| v.parse().ok()).ok_or("No file size")?;
    Ok((r.url().to_string(), total))
}

fn write_at(f: &File, buf: &[u8], off: u64) -> std::io::Result<()> {
    #[cfg(unix)]
    {
        use std::os::unix::fs::FileExt;
        f.write_all_at(buf, off)
    }
    #[cfg(windows)]
    {
        use std::os::windows::fs::FileExt;
        let mut d = 0;
        while d < buf.len() {
            d += f.seek_write(&buf[d..], off + d as u64)?;
        }
        Ok(())
    }
}

/// true when complete, false when stopped.
pub fn run(job: &Job, url: &str, dest: &Path) -> Result<bool, String> {
    let c = client();
    let (cdn, size) = probe(&c, url)?;
    let cdn = Mutex::new(cdn);
    job.total.store(size, Ordering::Relaxed);
    // already here, e.g. a text encoder shared by two picture makers
    if fs::metadata(dest).map(|m| m.len() == size).unwrap_or(false) {
        job.got.store(size, Ordering::Relaxed);
        return Ok(true);
    }
    if let Some(d) = dest.parent() {
        fs::create_dir_all(d).map_err(|e| e.to_string())?;
    }
    let part = PathBuf::from(format!("{}.part", dest.display()));
    let map_file = PathBuf::from(format!("{}.map", dest.display()));
    let n = size.div_ceil(CHUNK) as usize;
    let len = |i: usize| (size.min((i as u64 + 1) * CHUNK)) - i as u64 * CHUNK;
    let resumable = fs::metadata(&part).map(|m| m.len() == size).unwrap_or(false)
        && fs::metadata(&map_file).map(|m| m.len() == n as u64).unwrap_or(false);
    let map = Mutex::new(if resumable { fs::read(&map_file).map_err(|e| e.to_string())? } else { vec![0u8; n] });
    OpenOptions::new().create(true).write(true).truncate(!resumable).open(&part)
        .and_then(|f| f.set_len(size)).map_err(|e| format!("Couldn't create the file: {e}"))?;
    job.got.store((0..n).filter(|&i| map.lock().unwrap()[i] == 1).map(len).sum(), Ordering::Relaxed);

    let next = AtomicUsize::new(0);
    let error: Mutex<Option<String>> = Mutex::new(None);
    std::thread::scope(|s| {
        for _ in 0..CONNS {
            s.spawn(|| {
                let f = match OpenOptions::new().write(true).open(&part) {
                    Ok(f) => f,
                    Err(e) => return *error.lock().unwrap() = Some(e.to_string()),
                };
                loop {
                    if error.lock().unwrap().is_some() || job.stop.load(Ordering::Relaxed) {
                        return;
                    }
                    let i = next.fetch_add(1, Ordering::Relaxed);
                    if i >= n {
                        return;
                    }
                    if map.lock().unwrap()[i] == 1 {
                        continue;
                    }
                    let from = i as u64 * CHUNK;
                    match fetch(&c, job, url, &cdn, &f, from, from + len(i) - 1) {
                        Ok(()) => {
                            let mut m = map.lock().unwrap();
                            m[i] = 1;
                            let _ = fs::write(&map_file, &*m);
                        }
                        Err(e) => {
                            error.lock().unwrap().get_or_insert(e);
                        }
                    }
                }
            });
        }
    });
    if job.stop.load(Ordering::Relaxed) {
        return Ok(false);
    }
    if let Some(e) = error.into_inner().unwrap() {
        return Err(e);
    }
    let _ = fs::remove_file(dest);
    fs::rename(&part, dest).map_err(|e| format!("Couldn't save the file: {e}"))?;
    let _ = fs::remove_file(&map_file);
    Ok(true)
}

/// One range, retried with backoff; a failed try takes back the bytes it had counted.
fn fetch(c: &reqwest::blocking::Client, job: &Job, url: &str, cdn: &Mutex<String>, f: &File, from: u64, to: u64) -> Result<(), String> {
    let mut attempt = 0;
    loop {
        let mut counted = 0u64;
        let res: Result<(), String> = (|| {
            let link = cdn.lock().unwrap().clone();
            let mut r = c.get(&link).header("Range", format!("bytes={from}-{to}")).send().map_err(|e| e.to_string())?;
            match r.status().as_u16() {
                206 => {}
                401 | 403 | 410 => {
                    *cdn.lock().unwrap() = probe(c, url)?.0;
                    return Err("link expired".into());
                }
                s => return Err(format!("Download server said {s}")),
            }
            let mut buf = vec![0u8; 256 << 10];
            let mut pos = from;
            while pos <= to {
                if job.stop.load(Ordering::Relaxed) {
                    return Err("stopped".into());
                }
                let want = buf.len().min((to - pos + 1) as usize);
                let k = r.read(&mut buf[..want]).map_err(|e| e.to_string())?;
                if k == 0 {
                    return Err("Connection closed early".into());
                }
                write_at(f, &buf[..k], pos).map_err(|e| format!("Couldn't write: {e}"))?;
                pos += k as u64;
                counted += k as u64;
                job.got.fetch_add(k as u64, Ordering::Relaxed);
            }
            Ok(())
        })();
        match res {
            Ok(()) => return Ok(()),
            Err(e) => {
                job.got.fetch_sub(counted, Ordering::Relaxed);
                attempt += 1;
                if job.stop.load(Ordering::Relaxed) || attempt > 6 {
                    return Err(e);
                }
                std::thread::sleep(Duration::from_secs(1 << attempt.min(5)));
            }
        }
    }
}
