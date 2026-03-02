package org.example.compiler

import MiniKotlinBaseVisitor
import MiniKotlinParser.*
import org.antlr.v4.runtime.tree.RuleNode
import org.antlr.v4.runtime.tree.TerminalNode
import java.io.File

//TODO
// Optimize code:
//  use Java expressions where no function call needed
//  inline literals
// while via event loop

// Note to JetBrains team: I accidentally made an infinite loop in a Kotlin scratch file and
// that broke the whole scratch compiler and hogged my CPU until manual `killall java` intervention.
// (see example3, replace n2 -> n in condition)

/*
 * As per MiniKotlin.g4, functions with no arguments are not allowed. (They cannot be called.)
 * println is reserved and may not be used to define functions or variables.
 * Every block is a Thenable.
 * All variables are boxed (for mutability).
 * This compiler is more permissive than Kotlin in what it allows to run and doesn't output meaningful errors,
 * so you should use the regular Kotlin for debugging your code, but all valid Kotlin code runs correctly.
 */
class MiniKotlinCompiler : MiniKotlinBaseVisitor<String>() {

    fun compile(program: ProgramContext, className: String = "MiniProgram"): String {
        var prog : String = program.accept<String>(MiniKotlinStrVisitor()).prependIndent("    ");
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
    public static <T> void lit$(T val, Continuation<T> c) { c.accept(val); } // packs expression into a variable
    public static void if$(Thenable$<Boolean> expr, Thenable$<Void> then, Thenable$<Void> else_, Continuation<Void> c) {
        then$(expr, (cond) -> {if (cond) then.accept(c); else else_.accept(c);});
    }
    public static void while$(Thenable$<Boolean> expr, Thenable$<Void> loop, Continuation<Void> c) {
        then$(expr, (cond) -> {if (cond) loop.accept((v) -> while$(expr, loop, c)); else c.accept(null);});
    }
    public static void k$println(Void a, Continuation<Void> c) { Prelude.println("kotlin.Unit", c); }
    public static void k$println(Object a, Continuation<Void> c) { Prelude.println(a, c); }
    
    public static void mul$(int a, int b, Continuation<Integer> c) { c.accept(a*b); }
    public static void div$(int a, int b, Continuation<Integer> c) { c.accept(a/b); }
    public static void mod$(int a, int b, Continuation<Integer> c) { c.accept(a%b); }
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
    public static void not$(boolean a, Continuation<Boolean> c) { c.accept(!a); }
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
        File("build/out.java").writeText(prog);
        val prog2 = prog.replace("/\\*[a-zA-z ]*\\*/".toRegex(), "");
        File("build/MiniProgram.java").writeText(prog2);
        return prog;
    }

    class MiniKotlinStrVisitor : MiniKotlinBaseVisitor<String>() {
        // continuation, value and parameter counters
        private var cn : Int = 1;
        private var vn : Int = 1;
        private var pn : Int = 1;
        private var hell_rings = 0;

        private var expr_value : String = ""; // TODO put this into the visitor type so that it is returned explicitly


        override fun aggregateResult(aggregate: String?, nextResult: String): String {
            assert(false); // This should be handled explicitly.
            return aggregate + nextResult;
        }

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

        fun parseExprToThenable(ctx: ExpressionContext): String {
            // close all ;}) and wrap it up in a (c) -> {...}
            val outer_rings = hell_rings;
            hell_rings = 0;
            val expr = ctx.accept(this);
            val vi = expr_value;
            val closing : String = ";})".repeat(hell_rings);
            hell_rings = outer_rings;
            val ci = cn++;
            return $$"(c$$$ci) -> $$expr c$$$ci.accept($$vi)$$closing";
        }

        override fun visitFunctionCallExpr(ctx: FunctionCallExprContext): String {
            // IDENTIFIER LPAREN argumentList RPAREN
            //var ans : String = "exprs...{ FNAME(v$1, ..., (v$i) -> {"
            val args = ctx.argumentList();
            val nargs : Int = args.childCount; // TODO test multiarg
            val name : String = ctx.IDENTIFIER().text;
            var plist : String = "";
            var ans : String = "";
            for (i in 0..<nargs step 2 ) {
                ans += args.getChild(i).accept(this);
                val v_exp = expr_value;
                plist += $$"$$v_exp, ";
            }
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b FC*/"+$$"$$ans k$$$name($$plist(v$$$vi) -> {"+"/*e FC*/";
        }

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

        override fun visitParameter(ctx: ParameterContext): String {
            // IDENTIFIER COLON type
            val type : String = ctx.type().accept(this);
            val name : String = ctx.IDENTIFIER().text;
            return "/*b P*/"+type+" "+name+"/*e P*/";
        }

        override fun visitStatement(ctx: StatementContext): String {
            var ans = visitChildren(ctx);
            if (ctx.expression() != null) ans +="\n";
            return ans; // Special treatment in overrides
        }

        override fun visitIfStatement(ctx: IfStatementContext): String {
            // IF LPAREN expression RPAREN block (ELSE block)?
            val condition : String = parseExprToThenable(ctx.expression());
            val then : String = ctx.block(0).accept(this);
            var else_ : String = "passthrough$";
            if (ctx.ELSE() != null) {
                else_ = ctx.block(1).accept(this);
            }
            hell_rings++;
            val statement : String = $$"if$($$condition, $$then, $$else_, (c$$${cn++}) -> {";
            return "/*b If*/"+statement+"/*e If*/";
        }
        override fun visitWhileStatement(ctx: WhileStatementContext): String {
            // WHILE LPAREN expression RPAREN block
            val condition : String = parseExprToThenable(ctx.expression());
            val loop : String = ctx.block().accept(this);
            hell_rings++;
            val statement : String = $$"while$($$condition, $$loop, (c$$${cn++}) -> {";
            return "/*b While*/"+statement+"/*e While*/";
        }

        override fun visitVariableDeclaration(ctx: VariableDeclarationContext): String {
            // VAR IDENTIFIER COLON type ASSIGN expression
            // then$(expression, (c$2) -> { Int vname = c$2;
            val type : String = ctx.type().accept(this);
            val name : String = ctx.IDENTIFIER().text;
            val expr : String = parseExprToThenable(ctx.expression());
            val pi = pn++;
            hell_rings++;
            return "/*b VD*/"+$$"then$($$expr, ($$type p$$$pi) -> { \nBox$<$$type> k$$$name = new Box$(p$$$pi);"+"/*e VD*/\n";
        }
        override fun visitVariableAssignment(ctx: VariableAssignmentContext): String {
            // IDENTIFIER ASSIGN expression
            val name : String = ctx.IDENTIFIER().text;
            val expr : String = ctx.expression().accept(this);
            val v1 = expr_value;
            return "/*b VA*/"+$$"$$expr \nk$$$name.v = $$v1;"+"/*e VA*/\n";
        }

        override fun visitBlock(ctx: BlockContext): String {
            // LBRACE statement* RBRACE
            val n_statements = ctx.childCount - 2;
            val outer_rings = hell_rings;
            hell_rings = 0;
            val ci = cn++;
            val ci2 = cn++;
            var then_chain : String = "";
            for (i in 1..n_statements) then_chain += ctx.getChild(i).accept(this);
            then_chain += $$"c$$$ci2.accept(null)";
            then_chain += ";})".repeat(hell_rings);
            then_chain += ";";
            then_chain = then_chain.prependIndent("  ");
            hell_rings = outer_rings;
            val c_class = cn++;
            val c_func = cn++;
            // Use inner class for variable shadowing (allowed in Kotlin)
            return "\n/*b Block*/"+$$"(c$$$ci) -> {" +
                     $$"class c$$$c_class{" +
                      $$"<T> void m$$$c_func(Continuation<T> c$$$ci2)" +
                       $$"{\n$$then_chain\n}" +
                    $$"}new c$$$c_class().m$$$c_func(c$$$ci);}"+"/*e Block*/";
        }
        override fun visitReturnStatement(ctx: ReturnStatementContext): String {
            // RETURN expression?
            var thenable = "passthrough$";
            if (ctx.expression() != null)
                thenable = parseExprToThenable(ctx.expression());
            hell_rings++;
            return "/*b Return*/"+$$"return$($$thenable, c$, (c$$${cn++}) -> {"+"/*e Return*/";
        }

        override fun visitPrimaryExpr(ctx: PrimaryExprContext): String {
            return "/*b PE*/"+visitChildren(ctx)+"/*e PE*/";
        }

        override fun visitProgram(ctx: ProgramContext): String { return "/*b Program*/"+visitChildren(ctx)+"/*e Program*/\n"; }
        // Never called
        override fun visitParameterList(ctx: ParameterListContext): String { assert(false); return "/*b ParameterList*/"+visitChildren(ctx)+"/*e ParameterList*/"; }
        override fun visitArgumentList(ctx: ArgumentListContext): String { assert(false); return "/*b ArgumentList*/"+visitChildren(ctx)+"/*e ArgumentList*/"; }


        // TODO DRY the code
        override fun visitMulDivExpr(ctx: MulDivExprContext): String {
            // expression (MULT | DIV | MOD) expression
            val expr1 : String = ctx.expression(0).accept(this);
            val v1 = expr_value;
            val expr2 : String = ctx.expression(1).accept(this);
            val v2 = expr_value;
            val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
                MiniKotlinLexer.MULT -> "mul$";
                MiniKotlinLexer.DIV -> "div$";
                MiniKotlinLexer.MOD -> "mod$";
                else -> assert(false).toString();
            }
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b MulDivExpr*/"+$$"$$expr1 $$expr2 $$op($$v1, $$v2, (v$$$vi) -> {"+"/*e MulDivExpr*/";
        }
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
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b EqualityExpr*/"+$$"$$expr1 $$expr2 $$op($$v1, $$v2, (v$$$vi) -> {"+"/*e EqualityExpr*/";
        }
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
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b ComparisonExpr*/"+$$"$$expr1 $$expr2 $$op($$v1, $$v2, (v$$$vi) -> {"+"/*e ComparisonExpr*/";
        }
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
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b AddSubExpr*/"+$$"$$expr1 $$expr2 $$op($$v1, $$v2, (v$$$vi) -> {"+"/*e AddSubExpr*/";
        }
        override fun visitOrExpr(ctx: OrExprContext): String {
            // expression OR expression
            val expr1 : String = parseExprToThenable(ctx.expression(0));
            val expr2 : String = parseExprToThenable(ctx.expression(1));
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b OrExpr*/"+$$"or$($$expr1, $$expr2, (v$$$vi) -> {"+"/*e OrExpr*/";
        }
        override fun visitAndExpr(ctx: AndExprContext): String {
            // expression AND expression
            val expr1 : String = parseExprToThenable(ctx.expression(0));
            val expr2 : String = parseExprToThenable(ctx.expression(1));
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b AndExpr*/"+$$"and$($$expr1, $$expr2, (v$$$vi) -> {"+"/*e AndExpr*/";
        }
        override fun visitNotExpr(ctx: NotExprContext): String {
            // NOT expression
            val expr : String = ctx.expression().accept(this);
            val v1 = expr_value;
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b NotExpr*/"+$$"$$expr not$($$v1, (v$$$vi) -> {"+"/*e NotExpr*/";
        }
        override fun visitParenExpr(ctx: ParenExprContext): String {
            // LPAREN expression RPAREN
            expr_value = $$"($$expr_value)";
            return "/*b ParenExpr*/"+ctx.expression().accept(this)+"/*e ParenExpr*/";
        }

        override fun visitTerminal(node: TerminalNode): String {
            if (node.symbol.type == -1) // EOF
                return "/*EOF*/"
            return "/*b*/"+node.text+"/*e*/";
        }
        override fun visitIntLiteral(ctx: IntLiteralContext): String {
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b Int*/"+$$"lit$($${ctx.INTEGER_LITERAL().symbol.text}, (v$$$vi) -> {"+"/*e Int*/";
        }
        override fun visitStringLiteral(ctx: StringLiteralContext): String {
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            var string = ctx.STRING_LITERAL().symbol.text;
            string = string.replace("\\$", "$");
            return "/*b String*/"+$$"lit$($$string, (v$$$vi) -> {"+"/*e String*/"; // TODO
        }
        override fun visitBoolLiteral(ctx: BoolLiteralContext): String {
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b Bool*/"+$$"lit$($${ctx.BOOLEAN_LITERAL().symbol.text}, (v$$$vi) -> {"+"/*e Bool*/"; // TODO
        }
        override fun visitIdentifierExpr(ctx: IdentifierExprContext): String {
            val vi = vn++;
            hell_rings++;
            expr_value = $$"v$$$vi";
            return "/*b IdentifierExpr*/"+$$"lit$(k$$${ctx.IDENTIFIER().symbol.text}.v, (v$$$vi) -> {"+"/*e IdentifierExpr*/";
        }

    }

}
