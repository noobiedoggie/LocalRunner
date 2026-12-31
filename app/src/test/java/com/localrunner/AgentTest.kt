package com.localrunner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AgentTest {
    /** Expected text rendered from Qwen3.5-9B's official chat_template.jinja (enable_thinking=false). */
    @Test
    fun promptMatchesOfficialTemplate() {
        val tool = "{\"type\": \"function\", \"function\": {\"name\": \"web_search\", \"description\": \"Search the web.\", \"parameters\": {\"type\": \"object\", \"properties\": {\"query\": {\"type\": \"string\", \"description\": \"q\"}}, \"required\": [\"query\"]}}}"
        val generated = "<tool_call>\n<function=web_search>\n<parameter=query>\nx\n</parameter>\n</function>\n</tool_call>"
        val ours = Qwen35.system(listOf(tool), "Be brief.") + Qwen35.user("Hi", false) + generated + END + Qwen35.tools(listOf("R1", "R2"), false)
        assertEquals("<|im_start|>system\n# Tools\n\nYou have access to the following functions:\n\n<tools>\n{\"type\": \"function\", \"function\": {\"name\": \"web_search\", \"description\": \"Search the web.\", \"parameters\": {\"type\": \"object\", \"properties\": {\"query\": {\"type\": \"string\", \"description\": \"q\"}}, \"required\": [\"query\"]}}}\n</tools>\n\nIf you choose to call a function ONLY reply in the following format with NO suffix:\n\n<tool_call>\n<function=example_function_name>\n<parameter=example_parameter_1>\nvalue_1\n</parameter>\n<parameter=example_parameter_2>\nThis is the value for the second parameter\nthat can span\nmultiple lines\n</parameter>\n</function>\n</tool_call>\n\n<IMPORTANT>\nReminder:\n- Function calls MUST follow the specified format: an inner <function=...></function> block must be nested within <tool_call></tool_call> XML tags\n- Required parameters MUST be specified\n- You may provide optional reasoning for your function call in natural language BEFORE the function call, but NOT after\n- If there is no function call available, answer the question like normal with your current knowledge and do not tell the user about function calls\n</IMPORTANT>\n\nBe brief.<|im_end|>\n<|im_start|>user\nHi<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n<tool_call>\n<function=web_search>\n<parameter=query>\nx\n</parameter>\n</function>\n</tool_call><|im_end|>\n<|im_start|>user\n<tool_response>\nR1\n</tool_response>\n<tool_response>\nR2\n</tool_response><|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n", ours)
    }

    /** Rendered from Qwen4-35B-A3B's chat_template.jinja (enable_thinking=false), except the effort line, which we keep fixed. */
    @Test
    fun qwen4PromptMatchesOfficialTemplate() {
        val tool = "{\"type\": \"function\", \"function\": {\"name\": \"web_search\", \"description\": \"Search the web.\", \"parameters\": {\"type\": \"object\", \"properties\": {\"query\": {\"type\": \"string\", \"description\": \"q\"}}, \"required\": [\"query\"]}}}"
        val generated = "<tool_call>\n<function=web_search>\n<parameter=query>\nx\n</parameter>\n</function>\n</tool_call>"
        val ours = Qwen4.system(listOf(tool), "Be brief.") + Qwen4.user("Hi", false) + generated + END + Qwen4.tools(listOf("R1", "R2"), false)
        assertEquals("<|im_start|>system\nReasoning effort is set to off.\n\n# Tools\n\nYou may call one or more functions to assist with the user query.\n\nYou are provided with function signatures within <tools></tools> XML tags:\n<tools>\n{\"type\": \"function\", \"function\": {\"name\": \"web_search\", \"description\": \"Search the web.\", \"parameters\": {\"type\": \"object\", \"properties\": {\"query\": {\"type\": \"string\", \"description\": \"q\"}}, \"required\": [\"query\"]}}}\n</tools>\n\nIf you choose to call a function, use exactly this format:\n<tool_call>\n<function={function-name}>\n<parameter={parameter-name}>\n{parameter-value}\n</parameter>\n</function>\n</tool_call><|im_end|>\n<|im_start|>system\nBe brief.<|im_end|>\n<|im_start|>user\nHi<|im_end|>\n<|im_start|>assistant\n<think></think><tool_call>\n<function=web_search>\n<parameter=query>\nx\n</parameter>\n</function>\n</tool_call><|im_end|>\n<|im_start|>tool\nR1\n<|im_end|>\n<|im_start|>tool\nR2\n<|im_end|>\n<|im_start|>assistant\n<think></think>".replace("set to off", "set to ${Qwen4.EFFORT}"), ours)
    }

    @Test
    fun expandsOnlyShortTasks() {
        assertTrue(wantsExpansion("code me a snake game", false))
        assertTrue(wantsExpansion("Make a workout plan", false))
        assertTrue(wantsExpansion("snake game", true))
        assertTrue(!wantsExpansion("hi", false))
        assertTrue(!wantsExpansion("What is the capital of France?", false))
        assertTrue(!wantsExpansion("write " + "word ".repeat(40), false))
    }

    @Test
    fun parsesToolCalls() {
        val raw = "Let me check.\n\n<tool_call>\n<function=mcp_call>\n<parameter=server>\nGitHub\n</parameter>\n" +
            "<parameter=arguments>\n{\"q\": \"a\nb\"}\n</parameter>\n</function>\n</tool_call>\n<tool_call>\n<function=run_js>\n<parameter=code>\n1+1\n</parameter>\n</function>"
        val calls = parseToolCalls(raw)
        assertEquals(2, calls.size)
        assertEquals(Call("mcp_call", mapOf("server" to "GitHub", "arguments" to "{\"q\": \"a\nb\"}")), calls[0])
        assertEquals(Call("run_js", mapOf("code" to "1+1")), calls[1])
        assertEquals(emptyList<Call>(), parseToolCalls("<think>\n<tool_call>ignored</think>\n\nPlain answer."))
        assertEquals(mapOf("q" to "a\"b", "o" to "{\"k\":1}"), toolArgs("""{"q":"a\"b","o":{"k":1}}"""))
        assertEquals(emptyMap<String, String>(), toolArgs("{\"q\": \"cut of"))
        assertEquals(emptyMap<String, String>(), toolArgs(""))
        assertEquals("ab c", strip("a<tool_call>x</tool_call>b <prompt>p</prompt>c", "<tool_call>", "</tool_call>").let { strip(it, "<prompt>", "</prompt>") })
        assertEquals("Here: ", strip("Here: <tool_call>still writing", "<tool_call>", "</tool_call>"))
        assertTrue(isDone("DONE") && isDone(" done.") && isDone(""))
        assertFalse(isDone("Done! Here is the improved version:\n" + "x".repeat(200)))
        assertFalse(isDone("I fixed the bug in the jump code."))
    }

    @Test
    fun parsesSkillFrontmatter() {
        val s = parse("---\nname: email\ndescription: Write emails.\ntriggers: email, Reply \n---\n\n# Email\nBody")
        assertEquals("email", s.name)
        assertEquals("Write emails.", s.description)
        assertEquals(listOf("email", "reply"), s.triggers)
        assertEquals("# Email\nBody", s.body)
    }

    @Test
    fun everySkillIsComplete() {
        val files = java.io.File("src/main/assets/skills").listFiles { f -> f.name.endsWith(".md") }!!
        assertTrue(files.size >= 50)
        files.forEach { f ->
            val s = parse(f.readText())
            assertEquals(f.name, s.name + ".md")
            assertTrue(f.name, s.description.isNotEmpty() && s.triggers.isNotEmpty() && s.body.length > 800)
        }
    }

    @Test
    fun pkceMatchesRfc7636() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", Oauth.challengeOf("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test
    fun skillTitlesReadNaturally() {
        fun t(n: String) = Skill(n, "", emptyList(), "").title
        assertEquals("Email writing", t("email-writing"))
        assertEquals("SQL databases", t("sql-databases"))
        assertEquals("UI UX design", t("ui-ux-design"))
    }

    @Test
    fun fileNamesStayInTheChatFolder() {
        assertEquals("snake.html", safeName(" snake.html "))
        assertEquals("game/main.js", safeName("/game/../main.js"))
        assertEquals("etc/passwd", safeName("../../etc/passwd"))
        assertEquals("a/b.txt", safeName("a\\b.txt"))
        assertEquals(null, safeName(" / .. / . / "))
    }

    @Test
    fun zipsTheChatFiles() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        File(dir, "index.html").writeText("<p>hi</p>")
        File(dir, "css").mkdirs()
        File(dir, "css/style.css").writeText("p{}")
        File(dir, "old.zip").writeText("x")
        val out = File(dir, "site.zip")
        assertEquals(2, zipFiles(dir, emptySet(), out))
        val names = java.util.zip.ZipFile(out).use { z -> z.entries().toList().map { it.name }.sorted() }
        assertEquals(listOf("css/style.css", "index.html"), names)
        assertEquals(1, zipFiles(dir, setOf("index.html"), File(dir, "one.zip")))
        assertEquals(0, zipFiles(dir, setOf("missing.txt"), File(dir, "none.zip")))
        dir.deleteRecursively()
    }

    @Test
    fun pastedPagesBecomeFiles() {
        val page = "<!DOCTYPE html>\n<html><head><title>Retro Snake</title></head><body>" + "x".repeat(300) + "</body></html>"
        val answer = "Save this code as `snake.html` and open it.\n\n```html\n$page\n```\n\nHave fun!"
        val found = pastedFiles(answer)
        assertEquals(1, found.size)
        assertEquals("snake.html", found[0].name)
        assertEquals(page, found[0].code)
        assertEquals("Save this code as `snake.html` and open it.\n\n\n\nHave fun!", answer.replace(found[0].block, ""))
        assertEquals("retro-snake.html", pastedFiles("```html\n$page\n```")[0].name)
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\">" + "<circle r=\"1\"/>".repeat(30) + "</svg>"
        assertEquals("drawing.svg", pastedFiles("```svg\n$svg\n```")[0].name)
        assertEquals(0, pastedFiles("```python\nprint('hi')\n```\n```html\n<div>small</div>\n```").size)
    }
}
