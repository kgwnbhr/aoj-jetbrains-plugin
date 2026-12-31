package com.github.kgwnbhr.aoj.language

import java.io.File

data class LanguageProfile(
    val id: String,
    val displayName: String,
    val aojLanguageName: String,
    val fileExtension: String,
    val defaultFileName: String,
    val compileCommand: String,
    val runCommand: String,
    val defaultTemplate: String,
) {
    override fun toString(): String = "$displayName ($aojLanguageName)"
}

object LanguageProfiles {
    val GO = LanguageProfile(
        id = "go",
        displayName = "Go",
        aojLanguageName = "Go",
        fileExtension = "go",
        defaultFileName = "main.go",
        compileCommand = "go build -o {bin} {file}",
        runCommand = "{bin}",
        defaultTemplate = """
            // Problem: {{PROBLEM_ID}} - {{PROBLEM_TITLE}}
            // URL: {{PROBLEM_URL}}
            package main

            import (
            	"bufio"
            	"fmt"
            	"os"
            )

            func main() {
            	in := bufio.NewReaderSize(os.Stdin, 1<<20)
            	out := bufio.NewWriterSize(os.Stdout, 1<<20)
            	defer out.Flush()

            	// TODO: implement solution for {{PROBLEM_ID}}
            	_ = in
            	fmt.Fprintln(out, "")
            }
        """.trimIndent() + "\n",
    )

    val CPP23 = LanguageProfile(
        id = "cpp23",
        displayName = "C++23",
        aojLanguageName = "C++23",
        fileExtension = "cpp",
        defaultFileName = "main.cpp",
        compileCommand = "g++ -std=c++23 -O2 -Wall -Wextra -o {bin} {file}",
        runCommand = "{bin}",
        defaultTemplate = """
            // Problem: {{PROBLEM_ID}} - {{PROBLEM_TITLE}}
            // URL: {{PROBLEM_URL}}
            #include <bits/stdc++.h>
            using namespace std;

            int main() {
                ios::sync_with_stdio(false);
                cin.tie(nullptr);

                // TODO: implement solution for {{PROBLEM_ID}}
                return 0;
            }
        """.trimIndent() + "\n",
    )

    val PYTHON3 = LanguageProfile(
        id = "python3",
        displayName = "Python 3",
        aojLanguageName = "Python3",
        fileExtension = "py",
        defaultFileName = "main.py",
        compileCommand = "",
        runCommand = "python3 {file}",
        defaultTemplate = """
            # Problem: {{PROBLEM_ID}} - {{PROBLEM_TITLE}}
            # URL: {{PROBLEM_URL}}
            import sys


            def main() -> None:
                input_data = sys.stdin.read().split()
                _ = input_data


            if __name__ == "__main__":
                main()
        """.trimIndent() + "\n",
    )

    val RUST = LanguageProfile(
        id = "rust",
        displayName = "Rust",
        aojLanguageName = "Rust",
        fileExtension = "rs",
        defaultFileName = "main.rs",
        compileCommand = "rustc -O -o {bin} {file}",
        runCommand = "{bin}",
        defaultTemplate = """
            // Problem: {{PROBLEM_ID}} - {{PROBLEM_TITLE}}
            // URL: {{PROBLEM_URL}}
            use std::io::{self, Read};

            fn main() {
                let mut input = String::new();
                io::stdin().read_to_string(&mut input).unwrap();
                let _ = input;
            }
        """.trimIndent() + "\n",
    )

    val JAVA = LanguageProfile(
        id = "java",
        displayName = "Java",
        aojLanguageName = "JAVA",
        fileExtension = "java",
        defaultFileName = "Main.java",
        compileCommand = "javac -d {buildDir} {file}",
        runCommand = "java -cp {buildDir} Main",
        defaultTemplate = """
            // Problem: {{PROBLEM_ID}} - {{PROBLEM_TITLE}}
            // URL: {{PROBLEM_URL}}
            import java.io.*;
            import java.util.*;

            public class Main {
                public static void main(String[] args) throws Exception {
                    BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
                    StringBuilder sb = new StringBuilder();
                    // TODO: implement solution for {{PROBLEM_ID}}
                    System.out.print(sb);
                }
            }
        """.trimIndent() + "\n",
    )

    val ALL: List<LanguageProfile> = listOf(GO, CPP23, PYTHON3, RUST, JAVA)

    fun findById(id: String?): LanguageProfile =
        ALL.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GO

    fun findByExtension(extension: String?): LanguageProfile? =
        if (extension.isNullOrBlank()) null
        else ALL.firstOrNull { it.fileExtension.equals(extension, ignoreCase = true) }

    fun findByAojLanguage(aojLang: String?): LanguageProfile? =
        if (aojLang.isNullOrBlank()) null
        else ALL.firstOrNull { it.aojLanguageName.equals(aojLang, ignoreCase = true) }
}

/**
 * Augments PATH for GUI-launched JetBrains IDEs (especially on macOS where Homebrew / Go / Cargo
 * directories are often absent from launchd's default PATH).
 */
object ExecutableEnvironment {
    fun buildAugmentedPath(
        basePath: String? = System.getenv("PATH"),
        extraEntries: String = "",
        homeDir: String = System.getProperty("user.home", ""),
    ): String {
        val sep = File.pathSeparator
        val entries = LinkedHashSet<String>()

        extraEntries
            .split(sep, ",", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { entries.add(it) }

        if (!basePath.isNullOrBlank()) {
            basePath.split(sep).filter { it.isNotBlank() }.forEach { entries.add(it) }
        }

        val commonDirs = listOf(
            "/opt/homebrew/bin",
            "/usr/local/go/bin",
            "/usr/local/bin",
            "$homeDir/go/bin",
            "$homeDir/.cargo/bin",
            "$homeDir/.local/share/mise/shims",
            "$homeDir/.asdf/shims",
            "$homeDir/.goenv/shims",
            "$homeDir/.local/bin",
        )
        for (dir in commonDirs) {
            if (dir.isNotBlank() && File(dir).isDirectory) {
                entries.add(dir)
            }
        }

        return entries.joinToString(sep)
    }

    /**
     * Splits a command template string into argument tokens supporting single and double quotes.
     */
    fun tokenizeCommand(command: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escaped = false

        for (ch in command) {
            when {
                escaped -> {
                    current.append(ch)
                    escaped = false
                }
                ch == '\\' && !inSingle -> {
                    escaped = true
                }
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                }
                ch.isWhitespace() && !inSingle && !inDouble -> {
                    if (current.isNotEmpty()) {
                        tokens.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            tokens.add(current.toString())
        }
        return tokens
    }
}
