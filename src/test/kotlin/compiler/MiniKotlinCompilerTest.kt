package org.example.compiler

import MiniKotlinLexer
import MiniKotlinParser
import org.antlr.v4.runtime.CharStreams
import org.antlr.v4.runtime.CommonTokenStream
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.URLClassLoader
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

    fun compile_and_run_kotlinc(path: String): String {
        val source = Files.readString(Paths.get(path))
        val sourceFile = tempDir.resolve("ReferenceProgram.kt")
        Files.writeString(sourceFile, source)

        val outDir = tempDir.resolve("reference-classes")
        Files.createDirectories(outDir)

        val kotlinStdlibPath = Paths.get(kotlin.Unit::class.java.protectionDomain.codeSource.location.toURI()).toString()

        val compilerOutput = ByteArrayOutputStream()
        val exit = K2JVMCompiler().exec(
            PrintStream(compilerOutput),
            sourceFile.toString(),
            "-no-stdlib",
            "-no-reflect",
            "-classpath", kotlinStdlibPath,
            "-d", outDir.toString(),
        )
        assertTrue(
            exit == ExitCode.OK,
            "kotlinc compilation failed for $path with $exit:\n${compilerOutput}",
        )

        val classLoader = URLClassLoader(arrayOf(outDir.toUri().toURL()), this.javaClass.classLoader)
        val cls = classLoader.loadClass("ReferenceProgramKt")

        val oldOut = System.out
        val oldErr = System.err
        val outCapture = ByteArrayOutputStream()
        val errCapture = ByteArrayOutputStream()

        return try {
            System.setOut(PrintStream(outCapture))
            System.setErr(PrintStream(errCapture))

            try {
                val mainWithArgs = cls.getMethod("main", Array<String>::class.java)
                mainWithArgs.invoke(null, emptyArray<String>())
            } catch (_: NoSuchMethodException) {
                val mainNoArgs = cls.getMethod("main")
                mainNoArgs.invoke(null)
            }

            outCapture.toString()
        } finally {
            System.setOut(oldOut)
            System.setErr(oldErr)
        }
    }

    private fun normalizeOutput(text: String): String = text.replace("\r\n", "\n").trimEnd()

    fun assertContains(msg : String, a : String) : Unit {
        assertTrue(msg.contains(a), "Expected output to contain $a, but got: $msg")
    }

    fun assertInOrder(msg: String, vararg tokens: String): Unit {
        var searchFrom = 0
        for (token in tokens) {
            val idx = msg.indexOf(token, searchFrom)
            assertTrue(idx >= 0, "Expected output to contain token '$token' after index $searchFrom, but got: $msg")
            searchFrom = idx + token.length
        }
    }

    @Test
    fun `compile example_mini outputs 120 and 15`() {
        val output = compile_and_run("samples/examples/example.mini");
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
        val output = compile_and_run("samples/examples/example2.mini");
        assertContains(output, "120");
        assertContains(output, "15");
    }

    @Test
    fun `compile example_mini3 outputs 120 and 15`() {
        val output = compile_and_run("samples/examples/example3.mini");
        assertContains(output, "120");
        assertContains(output, "15");
    }

    @Test
    fun `compile arithmetic_mini outputs 51111115`() {
        val output = compile_and_run("samples/operators/arithmetic.mini");
        assertContains(output, "51111115");
    }

    @Test
    fun `compile bool_mini outputs 511111115`() {
        val output = compile_and_run("samples/logic/bool.mini");
        assertContains(output, "511111115");
    }

    @Test
    fun `compile comparisons_mini outputs 501111115`() {
        val output = compile_and_run("samples/operators/comparisons.mini");
        assertContains(output, "501111115");
    }

    @Test
    fun `compile equality_mini outputs 511111115`() {
        val output = compile_and_run("samples/operators/equality.mini");
        assertContains(output, "511111115");
    }

    @Test
    fun `compile shortcircuit_mini outputs 50000015`() {
        val output = compile_and_run("samples/logic/shortcircuit.mini");
        assertContains(output, "50000015");
        assertTrue(!output.contains("999"), "Expected output to not contain 999, but got: $output")
    }

    @Test
    fun `compile string_add_mini outputs string`() {
        val output = compile_and_run("samples/strings/string_add.mini");
        assertContains(output, "kotlin.Unit 1 true ab kotlin.Unit 1 true ab");
    }

    @Test
    fun `compile nest_mini outputs numbers`() {
        val output = compile_and_run("samples/examples/nest.mini");
        assertContains(output, "9 6 9 11 5 9 8 9 5 9 25 37 8 3 16 10 64 9 64 15 81 15 144 15 16 100 37");
    }

    @Test
    fun `compile integer_overflow_mini outputs negative`() {
        val output = compile_and_run("samples/operators/integer_overflow.mini");
        assertContains(output, "-1795204288");
    }

    @Test
    fun `compile unreachable_mini outputs 1a`() {
        val output = compile_and_run("samples/control_flow/unreachable.mini");
        assertContains(output, "1a");
        assertTrue(!output.contains("!"), "Expected output to not contain !, but got: $output")
    }

    @Test
    fun `compile next_prime_mini outputs prime in reasonable time`() {
        val output = compile_and_run("samples/examples/next_prime.mini");
        assertContains(output, "50021");
        // Stack overflow for higher
    }

    @Test
    fun `compile while_no_iteration_mini keeps initial value`() {
        val output = compile_and_run("samples/loops/while_no_iteration.mini");
        assertContains(output, "5");
    }

    @Test
    fun `compile arg_eval_order_mini evaluates left to right`() {
        val output = compile_and_run("samples/evaluation_order/arg_eval_order.mini");
        assertInOrder(output, "A", "B", "C", "6");
    }

    @Test
    fun `compile negative_div_mod_mini matches kotlin int semantics`() {
        val output = compile_and_run("samples/operators/negative_div_mod.mini");
        assertContains(output, "1111");
    }

    @Test
    fun `compile shortcircuit_eval_paths_mini evaluates only required sides`() {
        val output = compile_and_run("samples/logic/shortcircuit_eval_paths.mini");
        assertContains(output, "101");
        assertContains(output, "202");
        assertContains(output, "1011");
        assertTrue(!output.contains("303"), "Expected output to not contain 303, but got: $output")
        assertTrue(!output.contains("404"), "Expected output to not contain 404, but got: $output")
    }

    @Test
    fun `compile int_equality_large_mini matches kotlin equality semantics`() {
        val output = compile_and_run("samples/operators/int_equality_large.mini");
        assertTrue(output.trim() == "1", "Expected Kotlin semantics output '1', but got: $output")
    }

    @Test
    fun `compile int_inequality_large_mini matches kotlin inequality semantics`() {
        val output = compile_and_run("samples/operators/int_inequality_large.mini");
        assertTrue(output.trim() == "0", "Expected Kotlin semantics output '0', but got: $output")
    }

    @Test
    fun `compile return_not_last_in_block_mini does not execute post return code`() {
        val output = compile_and_run("samples/control_flow/return_not_last_in_block.mini");
        assertContains(output, "7")
        assertTrue(!output.contains("999"), "Expected output to not contain 999, but got: $output")
    }

    @Test
    fun `compile empty_if_block_mini matches kotlin block semantics`() {
        val output = compile_and_run("samples/control_flow/empty_if_block.mini");
        assertTrue(output.trim() == "42", "Expected Kotlin semantics output '42', but got: $output")
    }

    @Test
    fun `compile print_unit_value_mini matches kotlin unit string form`() {
        val output = compile_and_run("samples/control_flow/print_unit_value.mini");
        assertTrue(output.trim() == "kotlin.Unit", "Expected Kotlin semantics output 'kotlin.Unit', but got: $output")
    }

    @Test
    fun `compile shadowing_nested_block_mini matches kotlin shadowing behavior`() {
        val output = compile_and_run("samples/scope/shadowing_nested_block.mini");
        assertInOrder(output, "2", "1")
    }

    @Test
    fun `compile overloaded_main_mini matches kotlin function overload behavior`() {
        val output = compile_and_run("samples/functions/overloaded_main.mini");
        assertTrue(output.trim() == "2", "Expected Kotlin semantics output '2', but got: $output")
    }

    @Test
    fun `compile conditional_return_flow_mini matches kotlin control flow`() {
        val output = compile_and_run("samples/control_flow/conditional_return_flow.mini");
        assertInOrder(output, "1", "9", "2")
        val occurrencesOf9 = output.split("9").size - 1
        assertTrue(occurrencesOf9 == 1, "Expected exactly one '9' print, but got: $output")
    }

    @Test
    fun `compile return_inside_while_mini matches kotlin loop return semantics`() {
        val output = compile_and_run("samples/control_flow/return_inside_while.mini");
        assertInOrder(output, "3", "99")
    }

    @Test
    fun `compile java_keyword_identifier_mini matches kotlin identifier semantics`() {
        val output = compile_and_run("samples/identifiers/java_keyword_identifier.mini");
        assertTrue(output.trim() == "1", "Expected Kotlin semantics output '1', but got: $output")
    }

    @Test
    fun `compile java_keyword_function_name_mini matches kotlin identifier semantics`() {
        val output = compile_and_run("samples/identifiers/java_keyword_function_name.mini");
        assertTrue(output.trim() == "1", "Expected Kotlin semantics output '1', but got: $output")
    }

    @Test
    fun `compile shadowing_parameter_block_mini matches kotlin shadowing behavior`() {
        val output = compile_and_run("samples/scope/shadowing_parameter_block.mini");
        assertInOrder(output, "2", "1")
    }

    @Test
    fun `compile boolean_precedence_shortcircuit_mini matches kotlin semantics`() {
        val output = compile_and_run("samples/logic/boolean_precedence_shortcircuit.mini");
        assertInOrder(output, "1", "3", "4", "5", "9")
        assertTrue(!output.contains("2"), "Expected output to not contain 2, but got: $output")
    }

    @Test
    fun `compile comment_like_string_literal_mini preserves string content`() {
        val output = compile_and_run("samples/comments/comment_like_string_literal.mini");
        assertTrue(output.trim() == "/*abc*/", "Expected Kotlin semantics output '/*abc*/', but got: $output")
    }

    @Test
    fun `compile string_escaped_dollar_mini matches kotlin escaped dollar semantics`() {
        val output = compile_and_run("samples/strings/string_escaped_dollar.mini");
        assertTrue(output.trim() == "$", "Expected Kotlin semantics output '$', but got: $output")
    }

    @Test
    fun `compile string_escaped_newline_mini matches kotlin escaped newline semantics`() {
        val output = compile_and_run("samples/strings/string_escaped_newline.mini");
        assertTrue(output.contains("a\nb"), "Expected output to contain two-line text 'a\\nb' as an escaped newline, but got: $output")
        assertTrue(!output.contains("a\\nb"), "Expected output to not contain literal backslash-n sequence, but got: $output")
    }

    @Test
    fun `compile recursive_param_name_shadow_mini matches kotlin recursion semantics`() {
        val output = compile_and_run("samples/scope/recursive_param_name_shadow.mini");
        assertTrue(output.trim() == "120", "Expected Kotlin semantics output '120', but got: $output")
    }

    @Test
    fun `compile string_equality_semantics_mini matches kotlin value equality for strings`() {
        val output = compile_and_run("samples/strings/string_equality_semantics.mini")
        assertInOrder(output, "true", "false", "false", "true")
    }

    @Test
    fun `compile int_min_overflow_div_mod_mini matches kotlin int overflow and division semantics`() {
        val output = compile_and_run("samples/operators/int_min_overflow_div_mod.mini")
        assertInOrder(output, "-2147483648", "-2147483648", "0")
    }

    @Test
    fun `compile nested_shortcircuit_precedence_mini matches kotlin lazy boolean evaluation`() {
        val output = compile_and_run("samples/logic/nested_shortcircuit_precedence.mini")
        assertInOrder(output, "0", "2", "0", "9")
        assertTrue(!output.contains("1"), "Expected short-circuit to skip mark(1), but got: $output")
    }

    @Test
    fun `compile nested_call_eval_order_mini preserves nested call argument order`() {
        val output = compile_and_run("samples/evaluation_order/nested_call_eval_order.mini")
        assertInOrder(output, "1", "2", "2", "3", "6")
    }

    @Test
    fun `compile return_without_value_mini matches kotlin Unit return behavior`() {
        val output = compile_and_run("samples/control_flow/return_without_value.mini")
        assertInOrder(output, "1", "2")
    }

    @Test
    fun `compile while_condition_recheck_mini evaluates while condition before each iteration`() {
        val output = compile_and_run("samples/loops/while_condition_recheck.mini")
        assertInOrder(output, "0", "1", "2", "3", "3")
    }

    @Test
    fun `compile equality_precedence_chain_mini matches kotlin precedence with equality and booleans`() {
        val output = compile_and_run("samples/operators/equality_precedence_chain.mini")
        assertInOrder(output, "true", "true", "true")
    }

    @Test
    fun `compile while_false_shortcircuit_guard_mini avoids evaluating false_and_rhs`() {
        val output = compile_and_run("samples/logic/while_false_shortcircuit_guard.mini")
        assertTrue(output.trim() == "7", "Expected only '7' output, but got: $output")
        assertTrue(!output.contains("999"), "Expected guard RHS to not execute, but got: $output")
    }

    @Test
    fun `compile arithmetic_left_associativity_mini matches kotlin left associativity`() {
        val output = compile_and_run("samples/operators/arithmetic_left_associativity.mini")
        assertInOrder(output, "3", "2", "2")
    }

    @Test
    fun `compile and_or_chain_shortcircuit_mini matches kotlin lazy chain semantics`() {
        val output = compile_and_run("samples/logic/and_or_chain_shortcircuit.mini")
        assertInOrder(output, "1", "false", "4", "true")
        assertTrue(!output.contains("5"), "Expected OR to short-circuit after true lhs, but got: $output")
        assertTrue(!output.contains("6"), "Expected OR to short-circuit after true lhs, but got: $output")
    }

    @Test
    fun `compile not_equality_precedence_mini matches kotlin unary and boolean precedence`() {
        val output = compile_and_run("samples/operators/not_equality_precedence.mini")
        assertInOrder(output, "true", "true", "true")
    }

    @Test
    fun `compile nested_return_propagation_mini matches kotlin return flow through nested control`() {
        val output = compile_and_run("samples/control_flow/nested_return_propagation.mini")
        assertInOrder(output, "11", "22", "33")
    }

    @Test
    fun `compile argument_order_with_shortcircuit_arg_mini preserves call argument evaluation order`() {
        val output = compile_and_run("samples/evaluation_order/argument_order_with_shortcircuit_arg.mini")
        assertInOrder(output, "1", "0", "2", "3", "1")
    }

    @Test
    fun `compile while_nested_shortcircuit_condition_mini matches per_iteration condition semantics`() {
        val output = compile_and_run("samples/loops/while_nested_shortcircuit_condition.mini")
        assertInOrder(output, "0", "10", "1", "11", "2", "2")
        assertTrue(!output.contains("12"), "Expected RHS to be skipped when lhs is false, but got: $output")
    }

    @Test
    fun `compile paren_expr_basic_mini matches kotlin parenthesized arithmetic semantics`() {
        val output = compile_and_run("samples/functions/paren_expr_basic.mini")
        assertTrue(output.trim() == "21", "Expected Kotlin semantics output '21', but got: $output")
    }

    @Test
    fun `compile paren_expr_nested_calls_mini matches kotlin nested parentheses semantics`() {
        val output = compile_and_run("samples/functions/paren_expr_nested_calls.mini")
        assertTrue(output.trim() == "15", "Expected Kotlin semantics output '15', but got: $output")
    }

    @Test
    fun `compile multiarg_complex_order_mini preserves multiarg evaluation order`() {
        val output = compile_and_run("samples/evaluation_order/multiarg_complex_order.mini")
        assertInOrder(output, "2", "3", "2", "2", "2322")
    }

    @Test
    fun `compile string_escaped_dollar_text_mini matches escaped dollar text semantics`() {
        val output = compile_and_run("samples/strings/string_escaped_dollar_text.mini")
        assertTrue(output.trim() == "\$x \$ 1", "Expected Kotlin semantics output '\$x \$ 1', but got: $output")
    }

    @Test
    fun `compile comment_empty_block_mini ignores empty block comments`() {
        val output = compile_and_run("samples/comments/comment_empty_block.mini")
        assertTrue(output.trim() == "1", "Expected Kotlin semantics output '1', but got: $output")
    }

    @Test
    fun `compile comment_inside_expression_mini ignores inline block comments`() {
        val output = compile_and_run("samples/comments/comment_inside_expression.mini")
        assertTrue(output.trim() == "3", "Expected Kotlin semantics output '3', but got: $output")
    }

    @Test
    fun `compile java_keyword_multiple_identifiers_mini escapes multiple java keywords`() {
        val output = compile_and_run("samples/identifiers/java_keyword_multiple_identifiers.mini")
        assertTrue(output.trim() == "3", "Expected Kotlin semantics output '3', but got: $output")
    }

    @Test
    fun `compile unit_equality_eval_order_mini matches kotlin unit equality and order semantics`() {
        val output = compile_and_run("samples/evaluation_order/unit_equality_eval_order.mini")
        assertInOrder(output, "1", "2", "true", "3", "4", "false")
    }

    @Test
    fun `compile string_comparison_ops_mini matches kotlin string comparison semantics`() {
        val output = compile_and_run("samples/operators/string_comparison_ops.mini")
        assertInOrder(output, "true", "true", "true", "true")
    }

    @Test
    fun `compile binary_operand_eval_order_mini matches kotlin left_to_right operand evaluation`() {
        val output = compile_and_run("samples/evaluation_order/binary_operand_eval_order.mini")
        assertInOrder(output, "1", "2", "3", "7", "4", "5", "6", "-1")
    }

    @Test
    fun `compile equality_with_additive_context_mini preserves evaluation in nested equality`() {
        val output = compile_and_run("samples/operators/equality_with_additive_context.mini")
        assertInOrder(output, "1", "1", "2", "3", "true")
    }

    @Test
    fun `compile string_escaped_backslash_mini supports escaped backslash`() {
        val output = compile_and_run("samples/strings/string_escaped_backslash.mini")
        assertTrue(output.trim() == "a\\b", "Expected Kotlin semantics output 'a\\b', but got: $output")
    }

    @Test
    fun `differential cps compiler matches kotlinc on curated valid samples`() {
        val samples = Files.walk(Paths.get("samples")).use { stream ->
            stream
                .filter {
                    Files.isRegularFile(it) &&
                        it.fileName.toString().endsWith(".mini") &&
                        !it.toString().replace('\\', '/').contains("samples/bugs/")
                }
                .map { it.toString().replace('\\', '/') }
                .sorted()
                .toList()
        }

        assertTrue(samples.isNotEmpty(), "Expected at least one .mini sample in samples/")
        val total = samples.size

        for ((index, sample) in samples.withIndex()) {
            val current = index + 1
            val percent = (current * 100) / total
            print("\r[$current/$total $percent%] $sample")
            System.out.flush()

            val cpsOut = normalizeOutput(compile_and_run(sample))
            val kotlinOut = normalizeOutput(compile_and_run_kotlinc(sample))
            assertTrue(
                cpsOut == kotlinOut,
                "Output mismatch for $sample\nExpected(kotlinc): '$kotlinOut'\nActual(CPS): '$cpsOut'",
            )
        }
        println()
        println("Tested ${samples.size} samples.");
    }

    @Test
    fun `compile shadowing_after_assignment_mini matches kotlin scope semantics`() {
        val output = compile_and_run("samples/scope/shadowing_after_assignment.mini");
        assertInOrder(output, "3", "2")
    }

    @Test
    fun `compile not_precedence_and_mini matches kotlin operator precedence`() {
        val output = compile_and_run("samples/operators/not_precedence_and.mini");
        assertTrue(output.trim() == "0", "Expected Kotlin semantics output '0', but got: $output")
    }

    @Test
    fun `compile advanced_operator_precedence_mini matches kotlin multiplicative and additive precedence`() {
        val output = compile_and_run("samples/operators/advanced_operator_precedence.mini")
        assertInOrder(output, "89", "13", "10")
    }

    @Test
    fun `compile while_many_iterations_mini runs`() {
        val output = compile_and_run("samples/control_flow/while_many_iterations.mini")
        assertContains(output, "20000")
    }
}
