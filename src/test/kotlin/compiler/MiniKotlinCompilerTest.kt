package org.example.compiler

import MiniKotlinLexer
import MiniKotlinParser
import org.antlr.v4.runtime.CharStreams
import org.antlr.v4.runtime.CommonTokenStream
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MiniKotlinCompilerTest {

    @TempDir
    lateinit var tempDir: Path

    private fun parseString(source: String): MiniKotlinParser.ProgramContext {
        val input = CharStreams.fromString(source)
        val lexer = MiniKotlinLexer(input)
        val tokens = CommonTokenStream(lexer)
        val parser = MiniKotlinParser(tokens)
        return parser.program()
    }

    private fun parseFile(path: Path): MiniKotlinParser.ProgramContext {
        val input = CharStreams.fromPath(path)
        val lexer = MiniKotlinLexer(input)
        val tokens = CommonTokenStream(lexer)
        val parser = MiniKotlinParser(tokens)
        return parser.program()
    }

    private fun resolveStdlibPath(): Path? {
        val devPath = Paths.get("build", "stdlib")
        if (devPath.toFile().exists()) {
            val stdlibJar = devPath.toFile().listFiles()
                ?.firstOrNull { it.name.startsWith("stdlib") && it.name.endsWith(".jar") }
            if (stdlibJar != null) return stdlibJar.toPath()
        }
        return null
    }

    fun compile_and_run(path : String) : String {
        val examplePath = Paths.get(path)
        val program = parseFile(examplePath)

        val compiler = MiniKotlinCompiler()
        val javaCode = compiler.compile(program)

        val javaFile = tempDir.resolve("MiniProgram.java")
        Files.writeString(javaFile, javaCode)

        val javaCompiler = JavaRuntimeCompiler()
        val stdlibPath = resolveStdlibPath()
        val (compilationResult, executionResult) = javaCompiler.compileAndExecute(javaFile, stdlibPath)

        assertIs<CompilationResult.Success>(compilationResult, compilationResult.toString())
        assertIs<ExecutionResult.Success>(executionResult, executionResult.toString())

        val output = executionResult.stdout
        return output
    }

    fun assertContains(msg : String, a : String) : Unit {
        assertTrue(msg.contains(a), "Expected output to contain $a, but got: $msg")
    }

    @Test
    fun `compile example_mini outputs 120 and 15`() {
        val output = compile_and_run("samples/example.mini");
        assertContains(output, "120");
        assertContains(output, "15");
    }

    @Test
    fun `compile java_clean`() {
        val allEnvs = System.getenv()
        val javaCompiler = JavaRuntimeCompiler()
        val stdlibPath = resolveStdlibPath()
        val (compilationResult, executionResult) = javaCompiler.compileAndExecute(Paths.get("build/MiniProgram.java"), stdlibPath)
        println(compilationResult.toString())

        if (executionResult is ExecutionResult.Success) {
            val output = executionResult.stdout
            println(output);
        } else println(executionResult.toString())
    }

    @Test
    fun `compile example_mini2 outputs 120 and 15`() {
        val output = compile_and_run("samples/example2.mini");
        assertContains(output, "120");
        assertContains(output, "15");
    }

    @Test
    fun `compile example_mini3 outputs 120 and 15`() {
        val output = compile_and_run("samples/example3.mini");
        assertContains(output, "120");
        assertContains(output, "15");
    }

    @Test
    fun `compile arithmetic_mini outputs 51111115`() {
        val output = compile_and_run("samples/arithmetic.mini");
        assertContains(output, "51111115");
    }

    @Test
    fun `compile bool_mini outputs 511111115`() {
        val output = compile_and_run("samples/bool.mini");
        assertContains(output, "511111115");
    }

    @Test
    fun `compile comparisons_mini outputs 501111115`() {
        val output = compile_and_run("samples/comparisons.mini");
        assertContains(output, "501111115");
    }

    @Test
    fun `compile equality_mini outputs 511111115`() {
        val output = compile_and_run("samples/equality.mini");
        assertContains(output, "511111115");
    }

    @Test
    fun `compile shortcircuit_mini outputs 50000015`() {
        val output = compile_and_run("samples/shortcircuit.mini");
        assertContains(output, "50000015");
        assertTrue(!output.contains("999"), "Expected output to not contain 999, but got: $output")
    }

    @Test
    fun `compile string_add_mini outputs string`() {
        val output = compile_and_run("samples/string_add.mini");
        assertContains(output, "kotlin.Unit 1 true ab kotlin.Unit 1 true ab");
    }

    @Test
    fun `compile nest_mini outputs numbers`() {
        val output = compile_and_run("samples/nest.mini");
        assertContains(output, "9 6 9 11 5 9 8 9 5 9 25 37 8 3 16 10 64 9 64 15 81 15 144 15 16 100 37");
    }

    @Test
    fun `compile integer_overflow_mini outputs negative`() {
        val output = compile_and_run("samples/integer_overflow.mini");
        assertContains(output, "-1795204288");
    }

    @Test
    fun `compile unreachable_mini outputs 1a`() {
        val output = compile_and_run("samples/unreachable.mini");
        assertContains(output, "1a");
        assertTrue(!output.contains("!"), "Expected output to not contain !, but got: $output")
    }

    @Test
    fun `compile next_prime_mini outputs prime in reasonable time`() {
        val output = compile_and_run("samples/next_prime.mini");
        assertContains(output, "50021");
        // Stack overflow for higher
    }

}
