package org.example.compiler

import MiniKotlinBaseVisitor
import MiniKotlinParser.*
import org.antlr.v4.runtime.tree.RuleNode
import org.antlr.v4.runtime.tree.TerminalNode

//TODO
// Optimize code:
//  use Java expressions where no function call needed - difficult because this requires type checking
// while via event loop

// Note to JetBrains team: I accidentally made an infinite loop in a Kotlin scratch file and
// that broke the whole scratch compiler and hogged my CPU until manual `killall java` intervention.
// (see example3, replace n2 -> n in condition)

/**
 * MiniKotlin-to-Java compiler using continuation-passing style (CPS).
 *
 * ## Core terms
 * - **CPS** (continuation-passing style): instead of returning values directly, functions receive an
 *   extra callback parameter (the continuation) and pass the result to it. This is normally optimized
 *   using tail call optimization.
 * - **Continuation**: a function representing “what to do next” with a computed value (via a jump
 *   of execution to that function, without the ability to return).
 *   In generated Java this is `Continuation<T>`, and a result is produced via `c.accept(value)`.
 * - **Thenable**: a value-producing computation packaged as `Thenable$<T>`. All CPS functions with
 *   no parameters are Thenable in a sense that a `Continuation<T>` can be passed into a thenable like
 *   into a regular CPS function so that it is called after the computation. Having this type allows to
 *   express control flow logic simply as CPS function (CPS) combinators.
 *
 * ## High-level compilation strategy
 * 1. **Assume the general case first**: any expression may involve function calls.
 *    Therefore expression visitors initially lower into CPS chains and expose their last value via
 *    [expr_value].
 * 2. **Represent expression computations as Thenables**: [parseExprToThenable] wraps expression code into
 *    `(Continuation<T>) -> Unit`-like Java lambdas (`Thenable$<T>`).
 *    These act like regular CPS functions while also remaining a complete 
 *    piece of Java code, which can be passed into CPS combinators.
 * 3. **Compose with helper runtime functions**: generated Java uses combinator helpers such as `then$`, `if$`,
 *    `while$`, `and$`, `or$`, and typed operator helpers (`add$`, `eq$`, etc.). Java overload resolution
 *    helps match Kotlin-like operator behavior.
 * 4. **Simplify where safe**: some operations are emitted as direct Java expressions (for example,
 *    arithmetic in [visitMulDivExpr]) when no extra CPS call plumbing is required.
 *
 * ## Practical notes
 * - Variables are boxed (`Box$<T>`) to model mutability and assignment consistently across CPS lambdas.
 * - Blocks are emitted as thenables and chained in statement order.
 * - `main(): Unit` is translated to Java `public static void main(String[] args$)`.
 * - functions with no arguments are only allowed after a modification of the antlr grammar file.
 * - println may not be overloaded.
 *
 * This compiler prioritizes semantic execution over rich diagnostics. If source debugging is needed,
 * regular Kotlin tooling should be used.
 */
class MiniKotlinCompiler : MiniKotlinBaseVisitor<String>() {

    /**
     * Compiles a parsed MiniKotlin [program] into a Java source string containing
     * the CPS runtime helpers and generated user code.
     * The helpers are needed for two reasons:
     *  1) they transform lambdas into the appropriate type, typing the argument
     *  2) Java does type resolution to select the appropriate helper. This is done to ensure
     *  behavior consistent with Kotlin.
     */
    fun compile(program: ProgramContext, className: String = "MiniProgram"): String {
        var prog : String = program.accept<String>(this).prependIndent("    ");
        prog = $$"""
public class $$className {
    // $ is allowed in Java, but not in MiniKotlin.
    public static final Continuation<Void> plug$ = (v) -> {};
    public static final Continuation<Void> never$ = (v) -> {assert false;};
    private static final Continuation<Void> c$ = plug$; // For main()
    public static final Thenable$<Void> passthrough$ = (c) -> c.accept(null);
    public static interface Thenable$<T> { void accept(Continuation<T> c); } // simplifies a lot of things
    // Java doesn't allow unreachable statements but Kotlin does.
    public static <T> void return$(Thenable$<T> expr, Continuation<T> c, Continuation<T> after) { expr.accept(c); }
    public static <T> void then$(Thenable$<T> expr, Continuation<T> c) { expr.accept(c); }
    public static void if$(Thenable$<Boolean> expr, Thenable$<Void> then, Thenable$<Void> else_, Continuation<Void> c) {
        then$(expr, (cond) -> {if (cond) then.accept(c); else else_.accept(c);});
    }
    public static void while$(Thenable$<Boolean> expr, Thenable$<Void> loop, Continuation<Void> c) {
        then$(expr, (cond) -> {if (cond) loop.accept((v) -> while$(expr, loop, c)); else c.accept(null);});
    }
    public static void k$println(Void a, Continuation<Void> c) { Prelude.println("kotlin.Unit", c); }
    public static void k$println(Object a, Continuation<Void> c) { Prelude.println(a, c); }
    
    public static void add$(int a, int b, Continuation<Integer> c) { c.accept(a+b); }
    public static void sub$(int a, int b, Continuation<Integer> c) { c.accept(a-b); }
    public static void add$(String a, Void b, Continuation<String> c) { c.accept(a+"kotlin.Unit"); }
    public static <T> void add$(String a, T b, Continuation<String> c) { c.accept(a+b); }
    public static void lt$(int a, int b, Continuation<Boolean> c) { c.accept(a<b); }
    public static void gt$(int a, int b, Continuation<Boolean> c) { c.accept(a>b); }
    public static void le$(int a, int b, Continuation<Boolean> c) { c.accept(a<=b); }
    public static void ge$(int a, int b, Continuation<Boolean> c) { c.accept(a>=b); }
    public static void lt$(String a, String b, Continuation<Boolean> c) { c.accept(a.compareTo(b) < 0); }
    public static void gt$(String a, String b, Continuation<Boolean> c) { c.accept(a.compareTo(b) > 0); }
    public static void le$(String a, String b, Continuation<Boolean> c) { c.accept(a.compareTo(b) <= 0); }
    public static void ge$(String a, String b, Continuation<Boolean> c) { c.accept(a.compareTo(b) >= 0); }
    public static void eq$(int a, int b, Continuation<Boolean> c) { c.accept(a==b); }
    public static void neq$(int a, int b, Continuation<Boolean> c) { c.accept(a!=b); }
    public static void eq$(boolean a, boolean b, Continuation<Boolean> c) { c.accept(a==b); }
    public static void neq$(boolean a, boolean b, Continuation<Boolean> c) { c.accept(a!=b); }
    public static void eq$(Void a, Void b, Continuation<Boolean> c) { c.accept(true); }
    public static void neq$(Void a, Void b, Continuation<Boolean> c) { c.accept(false); }
    public static void eq$(String a, String b, Continuation<Boolean> c) { c.accept(a.compareTo(b) == 0); }
    public static void neq$(String a, String b, Continuation<Boolean> c) { c.accept(a.compareTo(b) != 0); }
    public static void and$(Thenable$<Boolean> a, Thenable$<Boolean> b, Continuation<Boolean> c) {
        then$(a, (a_val) -> {if (a_val) b.accept(c); else c.accept(false);});
    }
    public static void or$(Thenable$<Boolean> a, Thenable$<Boolean> b, Continuation<Boolean> c) {
        then$(a, (a_val) -> {if (!a_val) b.accept(c); else c.accept(true);});
    }
    public static class Box$<T> { public T v; public Box$(T v) { this.v = v;} }
    
    $$prog
}
        """.trimIndent();
//        File("build/out.java").writeText(prog);
//        val prog2 = prog.replace("/\\*[a-zA-z ]*\\*/".toRegex(), "");
//        File("build/MiniProgram.java").writeText(prog2);
        return prog;
    }

    // Monotonically increasing counters. This is done to avoid shadowing which is disallowed in Java.
    /** Monotonic counter for generated continuation variable names (`c$N`). */
    private var cn : Int = 1;
    /** Monotonic counter for generated intermediate expression variable names (`v$N`). */
    private var vn : Int = 1;
    /** Monotonic counter for generated formal parameter aliases (`p$N`). */
    private var pn : Int = 1;
    /** Number of currently open CPS lambda scopes that must be closed with `;})`. */
    private var callback_hell_rings = 0;

    /**
     * Side channel (return) used by expression visitors to expose the resulting Java expression
     * identifier/value produced by the last visited expression node.
     */
    private var expr_value : String = ""; // TODO put this into the visitor type so that it is returned explicitly


    /**
     * Visits all children and concatenates their generated Java fragments in order.
     * This is seldom called - explicit for loops allow necessary custom logic.
     */
    override fun visitChildren(node: RuleNode): String {
        var result: String = ""; // Don't override default to make sure all code is visited.
        val n = node.getChildCount();
        for (i in 0..<n) {
            if (!shouldVisitNextChild(node, result)) {
                break;
            }

            val c = node.getChild(i);
            val childResult: String = c.accept(this);
            result = result + childResult;
        }
        return result;
    }

    /**
     * Emits a Java CPS function declaration for a MiniKotlin function.
     *
     * Parameters are boxed to preserve mutability semantics, and `main(): Unit`
     * is translated to Java's `public static void main(String[] args$)` entrypoint.
     */
    override fun visitFunctionDeclaration(ctx: FunctionDeclarationContext): String {
        // FUN IDENTIFIER LPAREN parameterList? RPAREN COLON type block
        val type : String = ctx.type().accept(this);
        val name : String = ctx.IDENTIFIER().text;
        var boxes : String = "";
        var plist_text : String = "";
        if (ctx.parameterList() != null) {
            val plist : ParameterListContext = ctx.parameterList();
            // parameter (COMMA parameter)*
            val num_params = plist.childCount;
            for (i in 0..num_params step 2) {
                val pi = pn++;
                val param : ParameterContext = plist.getChild(i) as ParameterContext;
                val pname : String = param.IDENTIFIER().text;
                val ptype : String = param.type().accept(this);
                // IDENTIFIER COLON type
                plist_text += $$"$$ptype p$$$pi, ";
                boxes += $$"Box$<$$ptype> k$$$pname = new Box$(p$$$pi); ";
            }
        }
        var block : String = ctx.block().accept(this);
        block = $$"{\n    $${boxes}then$($$block, c$);}";
        if (name == "main" && type.contains("Void") && ctx.parameterList() == null)
            return "\n/*b FD*/"+$$"public static void main(String[] args$)"+block+"/*e FD*/";
        return "\n/*b FD*/"+$$"public static void k$$$name($${plist_text}Continuation<$$type> c$) "+block+"/*e FD*/\n";
    }

    /**
     * Lowers an expression subtree into a self-contained `Thenable$` lambda that can be consumed by
     * CPS helper combinators like `then$`, `if$`, `while$`, `and$`, and `or$`.
     */
    fun parseExprToThenable(ctx: ExpressionContext): String {
        // close all ;}) and wrap it up in a (c) -> {...}
        val outer_rings = callback_hell_rings;
        callback_hell_rings = 0;
        val expr = ctx.accept(this);
        val vi = expr_value;
        val closing : String = ";})".repeat(callback_hell_rings);
        callback_hell_rings = outer_rings;
        val ci = cn++;
        return $$"(c$$$ci) -> $$expr c$$$ci.accept($$vi)$$closing";
    }

    /**
     * Emits CPS call plumbing for a user function call expression.
     *
     * Arguments are evaluated left-to-right and then passed to `k$<name>` together with
     * a fresh continuation receiving the call result.
     */
    override fun visitFunctionCallExpr(ctx: FunctionCallExprContext): String {
        // IDENTIFIER LPAREN argumentList? RPAREN
        // "exprs...{ FNAME(v$1, ..., (v$i) -> {"
        val args = ctx.argumentList();
        val nargs : Int = args?.childCount ?: 0;
        val name : String = ctx.IDENTIFIER().text;
        var plist : String = "";
        var ans : String = "";
        for (i in 0..<nargs step 2 ) {
            ans += args.getChild(i).accept(this);
            val v_exp = expr_value;
            plist += $$"$$v_exp, ";
        }
        val vi = vn++;
        callback_hell_rings++;
        expr_value = $$"v$$$vi";
        return "/*b FC*/"+$$"$$ans k$$$name($$plist(v$$$vi) -> {"+"/*e FC*/";
    }

    /** Maps MiniKotlin type tokens to boxed Java type names used by generated CPS signatures. */
    override fun visitType(ctx: TypeContext): String {
        val type : String = when ((ctx.getChild(0) as TerminalNode).symbol.type) {
            MiniKotlinLexer.INT_TYPE -> "Integer";
            MiniKotlinLexer.BOOLEAN_TYPE -> "Boolean";
            MiniKotlinLexer.STRING_TYPE -> "String";
            MiniKotlinLexer.UNIT_TYPE -> "Void";
            else -> assert(false).toString();
        }
        return "/*b T*/"+type+"/*e T*/";
    }

    /** Emits Java parameter declaration text for grammar-level parameter nodes. */
    override fun visitParameter(ctx: ParameterContext): String {
        // IDENTIFIER COLON type
        val type : String = ctx.type().accept(this);
        val name : String = ctx.IDENTIFIER().text;
        return "/*b P*/"+type+" "+name+"/*e P*/";
    }

    /**
     * Emits code for a statement and appends a newline for expression statements to keep
     * generated output readable and statement boundaries explicit.
     */
    override fun visitStatement(ctx: StatementContext): String {
        var ans = visitChildren(ctx);
        if (ctx.expression() != null) ans +="\n";
        return ans; // Special treatment in overrides
    }

    /** Emits a CPS `if$` call with lowered condition and branch blocks. */
    override fun visitIfStatement(ctx: IfStatementContext): String {
        // IF LPAREN expression RPAREN block (ELSE block)?
        val condition : String = parseExprToThenable(ctx.expression());
        val then : String = ctx.block(0).accept(this);
        var else_ : String = "passthrough$";
        if (ctx.ELSE() != null) {
            else_ = ctx.block(1).accept(this);
        }
        callback_hell_rings++;
        val statement : String = $$"if$($$condition, $$then, $$else_, (c$$${cn++}) -> {";
        return "/*b If*/"+statement+"/*e If*/";
    }
    /** Emits a CPS `while$` call with lowered condition and loop body block. */
    override fun visitWhileStatement(ctx: WhileStatementContext): String {
        // WHILE LPAREN expression RPAREN block
        val condition : String = parseExprToThenable(ctx.expression());
        val loop : String = ctx.block().accept(this);
        callback_hell_rings++;
        val statement : String = $$"while$($$condition, $$loop, (c$$${cn++}) -> {";
        return "/*b While*/"+statement+"/*e While*/";
    }

    /**
     * Emits a mutable variable declaration by evaluating initializer expression and
     * storing it into a generated `Box$<T>` wrapper.
     */
    override fun visitVariableDeclaration(ctx: VariableDeclarationContext): String {
        // VAR IDENTIFIER COLON type ASSIGN expression
        // then$(expression, (c$2) -> { Int vname = c$2;
        val type : String = ctx.type().accept(this);
        val name : String = ctx.IDENTIFIER().text;
        val expr : String = parseExprToThenable(ctx.expression());
        val pi = pn++;
        callback_hell_rings++;
        return "/*b VD*/"+$$"then$($$expr, ($$type p$$$pi) -> { \nBox$<$$type> k$$$name = new Box$(p$$$pi);"+"/*e VD*/\n";
    }
    /** Emits assignment into an existing boxed local (`k$name.v = ...`). */
    override fun visitVariableAssignment(ctx: VariableAssignmentContext): String {
        // IDENTIFIER ASSIGN expression
        val name : String = ctx.IDENTIFIER().text;
        val expr : String = ctx.expression().accept(this);
        val v1 = expr_value;
        return "/*b VA*/"+$$"$$expr \nk$$$name.v = $$v1;"+"/*e VA*/\n";
    }

    /**
     * Emits a block as a `Thenable$<Void>` lambda that chains contained statements in CPS.
     *
     * An inner helper class/method is generated to preserve Kotlin-style shadowing rules.
     */
    override fun visitBlock(ctx: BlockContext): String {
        // LBRACE statement* RBRACE
        val n_statements = ctx.childCount - 2;
        val outer_rings = callback_hell_rings;
        callback_hell_rings = 0;
        val ci = cn++;
        val ci2 = cn++;
        var then_chain : String = "";
        for (i in 1..n_statements) then_chain += ctx.getChild(i).accept(this);
        then_chain += $$"c$$$ci2.accept(null)";
        then_chain += ";})".repeat(callback_hell_rings);
        then_chain += ";";
        then_chain = then_chain.prependIndent("  ");
        callback_hell_rings = outer_rings;
        val c_class = cn++;
        val c_func = cn++;
        // Use inner class for variable shadowing (allowed in Kotlin)
        return "\n/*b Block*/"+$$"(c$$$ci) -> {" +
                 $$"class c$$$c_class{" +
                  $$"<T> void m$$$c_func(Continuation<T> c$$$ci2)" +
                   $$"{\n$$then_chain\n}" +
                $$"}new c$$$c_class().m$$$c_func(c$$$ci);}"+"/*e Block*/";
    }
    /** Emits CPS return flow by invoking `return$` with optional expression thenable. */
    override fun visitReturnStatement(ctx: ReturnStatementContext): String {
        // RETURN expression?
        var thenable = "passthrough$";
        if (ctx.expression() != null)
            thenable = parseExprToThenable(ctx.expression());
        callback_hell_rings++;
        return "/*b Return*/"+$$"return$($$thenable, c$, (c$$${cn++}) -> {"+"/*e Return*/";
    }

    /** Visits and forwards primary expression lowering. */
    override fun visitPrimaryExpr(ctx: PrimaryExprContext): String {
        return "/*b PE*/"+visitChildren(ctx)+"/*e PE*/";
    }

    /** Emits top-level program by concatenating all function declarations. */
    override fun visitProgram(ctx: ProgramContext): String { return "/*b Program*/"+visitChildren(ctx)+"/*e Program*/\n"; }

    // TODO DRY the code
    /** Emits eager Java infix arithmetic for `*`, `/`, and `%` after visiting both operands. */
    override fun visitMulDivExpr(ctx: MulDivExprContext): String {
        // expression (MULT | DIV | MOD) expression
        val expr1 : String = ctx.expression(0).accept(this);
        val v1 = expr_value;
        val expr2 : String = ctx.expression(1).accept(this);
        val v2 = expr_value;
        val op : String = (ctx.getChild(1) as TerminalNode).symbol.text;
        expr_value = $"$v1 $op $v2";
        return "/*b MulDivExpr*/"+$"$expr1 $expr2 "+"/*e MulDivExpr*/";
    }
    /** Emits CPS equality operation dispatch (`eq$` / `neq$`) with runtime overload resolution. */
    override fun visitEqualityExpr(ctx: EqualityExprContext): String {
        // expression (EQ | NEQ) expression
        val expr1 : String = ctx.expression(0).accept(this);
        val v1 = expr_value;
        val expr2 : String = ctx.expression(1).accept(this);
        val v2 = expr_value;
        val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
            MiniKotlinLexer.EQ -> "eq$";
            MiniKotlinLexer.NEQ -> "neq$";
            else -> assert(false).toString();
        }
        val vi = vn++;
        callback_hell_rings++;
        expr_value = $$"v$$$vi";
        return "/*b EqualityExpr*/"+$$"$$expr1 $$expr2 $$op($$v1, $$v2, (v$$$vi) -> {"+"/*e EqualityExpr*/";
    }
    /** Emits CPS comparison operation dispatch (`lt$`, `gt$`, `le$`, `ge$`). */
    override fun visitComparisonExpr(ctx: ComparisonExprContext): String {
        // expression (LT | GT | LE | GE) expression
        val expr1 : String = ctx.expression(0).accept(this);
        val v1 = expr_value;
        val expr2 : String = ctx.expression(1).accept(this);
        val v2 = expr_value;
        val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
            MiniKotlinLexer.LT -> "lt$";
            MiniKotlinLexer.GT -> "gt$";
            MiniKotlinLexer.LE -> "le$";
            MiniKotlinLexer.GE -> "ge$";
            else -> assert(false).toString();
        }
        val vi = vn++;
        callback_hell_rings++;
        expr_value = $$"v$$$vi";
        return "/*b ComparisonExpr*/"+$$"$$expr1 $$expr2 $$op($$v1, $$v2, (v$$$vi) -> {"+"/*e ComparisonExpr*/";
    }
    /** Emits CPS addition/subtraction dispatch (`add$` / `sub$`). */
    override fun visitAddSubExpr(ctx: AddSubExprContext): String {
        // expression (PLUS | MINUS) expression
        val expr1 : String = ctx.expression(0).accept(this);
        val v1 = expr_value;
        val expr2 : String = ctx.expression(1).accept(this);
        val v2 = expr_value;
        val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
            MiniKotlinLexer.PLUS -> "add$";
            MiniKotlinLexer.MINUS -> "sub$";
            else -> assert(false).toString();
        }
        val vi = vn++;
        callback_hell_rings++;
        expr_value = $$"v$$$vi";
        return "/*b AddSubExpr*/"+$$"$$expr1 $$expr2 $$op($$v1, $$v2, (v$$$vi) -> {"+"/*e AddSubExpr*/";
    }
    /** Emits short-circuiting logical OR via CPS helper `or$`. */
    override fun visitOrExpr(ctx: OrExprContext): String {
        // expression OR expression
        val expr1 : String = parseExprToThenable(ctx.expression(0));
        val expr2 : String = parseExprToThenable(ctx.expression(1));
        val vi = vn++;
        callback_hell_rings++;
        expr_value = $$"v$$$vi";
        return "/*b OrExpr*/"+$$"or$($$expr1, $$expr2, (v$$$vi) -> {"+"/*e OrExpr*/";
    }
    /** Emits short-circuiting logical AND via CPS helper `and$`. */
    override fun visitAndExpr(ctx: AndExprContext): String {
        // expression AND expression
        val expr1 : String = parseExprToThenable(ctx.expression(0));
        val expr2 : String = parseExprToThenable(ctx.expression(1));
        val vi = vn++;
        callback_hell_rings++;
        expr_value = $$"v$$$vi";
        return "/*b AndExpr*/"+$$"and$($$expr1, $$expr2, (v$$$vi) -> {"+"/*e AndExpr*/";
    }
    /** Emits unary logical negation by prefixing `!` to the lowered expression value. */
    override fun visitNotExpr(ctx: NotExprContext): String {
        // NOT expression
        val expr : String = ctx.expression().accept(this);
        expr_value = "!"+expr_value;
        return "/*b NotExpr*/"+expr+"/*e NotExpr*/";
    }
    /** Emits parenthesized expression text to preserve explicit grouping in generated Java. */
    override fun visitParenExpr(ctx: ParenExprContext): String {
        // LPAREN expression RPAREN
        expr_value = $$"($$expr_value)";
        return "/*b ParenExpr*/"+ctx.expression().accept(this)+"/*e ParenExpr*/";
    }

    /** Lowers integer literals by exposing raw token text through [expr_value]. */
    override fun visitIntLiteral(ctx: IntLiteralContext): String {
        expr_value = ctx.INTEGER_LITERAL().symbol.text;
        return "/*Int*/";
    }
    /**
     * Lowers string literals and unescapes $.
     */
    override fun visitStringLiteral(ctx: StringLiteralContext): String {
        var string = ctx.STRING_LITERAL().symbol.text;
        string = string.replace("\\$", "$");
        expr_value = string;
        return "/*String*/";
    }
    /** Lowers boolean literals by copying token text to [expr_value]. */
    override fun visitBoolLiteral(ctx: BoolLiteralContext): String {
        expr_value = ctx.BOOLEAN_LITERAL().symbol.text;
        return "/*Bool*/";
    }
    /** Resolves identifier expressions to the corresponding unboxed local (`k$<name>.v`). */
    override fun visitIdentifierExpr(ctx: IdentifierExprContext): String {
        expr_value = $$"k$$${ctx.IDENTIFIER().symbol.text}.v";
        return "/*Identifier*/";
    }

    // Unreachable methods

    /**
     * Partially disabled terminal node visitor.
     *
     * EOF is represented by a dedicated marker.
     * All other nodes should be processed explicitly.
     */
    override fun visitTerminal(node: TerminalNode): String {
        if (node.symbol.type == -1) // EOF
            return "/*EOF*/"
        assert(false, {node.text});
        return "/*b*/"+node.text+"/*e*/";
    }

    /**
     * Disabled aggregation strategy.
     *
     * This visitor relies on explicit concatenation in each override with custom logic,
     * so calling the default aggregator indicates a bug in traversal logic.
     */
    override fun aggregateResult(aggregate: String?, nextResult: String): String {
        assert(false); // This should be handled explicitly.
        return aggregate + nextResult;
    }

    /**
     * Disabled default result producer.
     *
     * This visitor relies on heavy custom logic and translation of all literals,
     * so this function should never be called.
     */
    override fun defaultResult(): String? {
        assert(false);
        return null;
    }

    /** Unused by design; parameter list handling is performed in [visitFunctionDeclaration]. */
    override fun visitParameterList(ctx: ParameterListContext): String { assert(false); return "/*b ParameterList*/"+visitChildren(ctx)+"/*e ParameterList*/"; }
    /** Unused by design; argument list handling is performed in [visitFunctionCallExpr]. */
    override fun visitArgumentList(ctx: ArgumentListContext): String { assert(false); return "/*b ArgumentList*/"+visitChildren(ctx)+"/*e ArgumentList*/"; }


}
