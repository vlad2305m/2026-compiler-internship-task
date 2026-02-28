package org.example.compiler

import MiniKotlinBaseVisitor
import MiniKotlinParser.*
import org.antlr.v4.runtime.tree.RuleNode
import org.antlr.v4.runtime.tree.TerminalNode
import java.io.File

//TODO
// Box everything
// Transpile to Java
// Translate everything to CPS
// Add tests
// String comparison?
// || culling ?
// String +

/*
 * Every expression is a Thenable.
 * Overloads are not allowed because everything is an object.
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
    public static <T> void return$(Thenable$<T> expr, Continuation<T> c) { expr.accept(c); }
    public static <T> void then$(Thenable$<T> expr, Continuation<T> c) { expr.accept(c); }
    public static <T> void literal$(T val, Continuation<T> c) { c.accept(val); }
    public static void if$(Thenable$<Boolean> expr, Thenable$<Void> then, Thenable$<Void> else_, Continuation<Void> c) {
        then$(expr, (cond) -> {if (cond) then.accept(c); else else_.accept(c);});
    }
    public static void println(Object a, Continuation<Void> c) { Prelude.println(a, c); } // TODO just import
    
    // TODO mul div mod
    public static void mul$(Thenable$<Integer> expr1, Thenable$<Integer> expr2, Continuation<Integer> c) {
        then$(expr1, (a) -> then$(expr2, (b) -> c.accept(a*b)));
    }
    // TODO add sub String
    public static void add$(Thenable$<Integer> expr1, Thenable$<Integer> expr2, Continuation<Integer> c) {
        then$(expr1, (a) -> then$(expr2, (b) -> c.accept(a+b)));
    }
    public static void sub$(Thenable$<Integer> expr1, Thenable$<Integer> expr2, Continuation<Integer> c) {
        then$(expr1, (a) -> then$(expr2, (b) -> c.accept(a-b)));
    }
    // TODO LT | GT | LE | GE String
    public static void lt$(Thenable$<Integer> expr1, Thenable$<Integer> expr2, Continuation<Boolean> c) {
        then$(expr1, (a) -> then$(expr2, (b) -> c.accept(a<b)));
    }
    public static void gt$(Thenable$<Integer> expr1, Thenable$<Integer> expr2, Continuation<Boolean> c) {
        then$(expr1, (a) -> then$(expr2, (b) -> c.accept(a>b)));
    }
    public static void le$(Thenable$<Integer> expr1, Thenable$<Integer> expr2, Continuation<Boolean> c) {
        then$(expr1, (a) -> then$(expr2, (b) -> c.accept(a<=b)));
    }
    public static void ge$(Thenable$<Integer> expr1, Thenable$<Integer> expr2, Continuation<Boolean> c) {
        then$(expr1, (a) -> then$(expr2, (b) -> c.accept(a>=b)));
    }
    // TODO eq neq
    // TODO and or
    
    $$prog
}
        """.trimIndent();
        File("build/out.java").writeText(prog);
        prog = prog.replace("/\\*[a-zA-z ]*\\*/".toRegex(), "");
        File("build/MiniProgram.java").writeText(prog);
        return prog;
    }

    class MiniKotlinStrVisitor : MiniKotlinBaseVisitor<String>() {
        // continuation and parameter counters
        private var cn : Int = 1;
        private var pn : Int = 1;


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
                val childResult: String? = c.accept<String?>(this);
                if (childResult == null)
                    assert(false); // Assert there is a custom visitor.
                result = result +" "+ childResult!!;
            }
            return result;
        }

        override fun visitFunctionDeclaration(ctx: FunctionDeclarationContext): String {
            // FUN IDENTIFIER LPAREN parameterList? RPAREN COLON type block
            val type : String = ctx.type().accept(this);
            val name : String = ctx.IDENTIFIER().text;
            var plist_text : String = ctx.parameterList()?.accept(this) ?: "";
            var ci = cn++; // This is required to allow functions ending without a return statement
            var block : String = ctx.block().accept(this);
            block = $$"{then$((c$$$ci) -> $$block, c$);}"
            if (name == "main") return "\n/*b FD*/"+$$"public static void main(String[] args$)\n"+block+"/*e FD*/";
            if (!plist_text.isBlank()) plist_text += ", ";
            return "\n/*b FD*/"+$$"public static void $$name($${plist_text}Continuation<$$type> c$)\n"+block+"/*e FD*/\n";
        }

        override fun visitFunctionCallExpr(ctx: FunctionCallExprContext): String {
            // IDENTIFIER LPAREN argumentList RPAREN
            //var thennable : String = "(c$1) -> then$(expr1, (p$1) -> FNAME(p$1, c$1))"
            val args = ctx.argumentList();
            val nargs : Int = args.childCount; // TODO test
            val name : String = ctx.IDENTIFIER().text;
            val ci = cn++;
            var pn2 = pn;
            var thennable : String = $$"(c$$$ci) -> ";
            for (i in 0..<nargs step 2 ) {
                thennable += $$"then$(";
                thennable += args.getChild(i).accept(this);
                thennable += $$", (p$$${pn++}) -> ";
            }
            thennable += "$name(";
            for (i in 0..<nargs step 2 ) thennable += $$"p$$${pn2++}, ";
            thennable += $$"c$$$ci)";
            for (i in 0..<nargs step 2 ) thennable += ")";
            return "/*b FC*/"+thennable+"/*e FC*/";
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
            // Statements are chained via then$(statement, (c$2) -> next_statement)
            // Note: c$2 implicitly voided.
            if (ctx.expression() == null) return visitChildren(ctx); // Special treatment in overrides
            val thenable : String = visitChildren(ctx);
            return "/*b Statement*/"+$$"then$($$thenable, (c$$${cn++}) -> {"+"/*e Statement*/"+"\n";
        }
        override fun visitIfStatement(ctx: IfStatementContext): String {
            // IF LPAREN expression RPAREN block (ELSE block)?
            val condition : String = ctx.expression().accept(this);
            val then_ci = cn++;
            val then_b : String = ctx.block(0).accept(this);
            val then : String = $$"(c$$$then_ci) -> $$then_b";
            var else_ : String = "passthrough$";
            if (ctx.ELSE() != null) {
                val else_ci = cn++;
                val else_b: String = ctx.block(1).accept(this);
                else_ = $$"(c$$$else_ci) -> $$else_b";
            }
            val statement : String = $$"if$($$condition, $$then, $$else_, (c$$${cn++}) -> {";
            return "/*b If*/"+statement+"/*e If*/";
        }

        override fun visitVariableDeclaration(ctx: VariableDeclarationContext): String {
            // VAR IDENTIFIER COLON type ASSIGN expression
            // then$(expression, (c$2) -> { Int vname = c$2;
            val type : String = ctx.type().accept(this);
            val name : String = ctx.IDENTIFIER().text;
            val expr : String = ctx.expression().accept(this);
            val pi = pn++;
            return "/*b VD*/"+$$"then$($$expr, (p$$$pi) -> { $$type $$name = p$$$pi;"+"/*e VD*/";
        }

        override fun visitBlock(ctx: BlockContext): String {
            // LBRACE statement* RBRACE
            assert(ctx.RBRACE() != null); // No double visit.
            var n_statements = ctx.childCount - 2;
            ctx.removeLastChild(); // Remove the brace.
            val has_return = (ctx.getChild(n_statements) as StatementContext).returnStatement() != null;
            val ci_block = cn-1; // callback of continuation after this block is the last used callback.
            var then_chain : String = visitChildren(ctx);
            if (!has_return) then_chain += $$"c$$$ci_block.accept(null)";
            else n_statements--;
            for (i in 1..n_statements) then_chain += ";})";
            then_chain += ";\n}"
            then_chain.prependIndent(" ");
            return "\n/*b Block*/"+then_chain+"/*e Block*/";
        }
        override fun visitReturnStatement(ctx: ReturnStatementContext): String {
            // RETURN expression?
            var thennable = "passthrough$";
            if (ctx.expression() != null)
                thennable = ctx.expression().accept(this);
            return "/*b Return*/"+$$"return$($$thennable, c$)"+"/*e Return*/";
        }

        override fun visitPrimaryExpr(ctx: PrimaryExprContext): String {
            // TODO fix paren expression
            return "/*b PE*/"+visitChildren(ctx)+"/*e PE*/";
        }

        override fun visitProgram(ctx: ProgramContext): String { return "/*b Program*/"+visitChildren(ctx)+"/*e Program*/\n"; }
        override fun visitParameterList(ctx: ParameterListContext): String { return "/*b ParameterList*/"+visitChildren(ctx)+"/*e ParameterList*/"; }
        // TODO
        override fun visitVariableAssignment(ctx: VariableAssignmentContext): String { return "/*b VariableAssignment*/"+visitChildren(ctx)+"/*e VariableAssignment*/"; }
        override fun visitWhileStatement(ctx: WhileStatementContext): String { return "/*b WhileStatement*/"+visitChildren(ctx)+"/*e WhileStatement*/"; }


        // TODO DRY the code
        override fun visitMulDivExpr(ctx: MulDivExprContext): String {
            // expression (MULT | DIV | MOD) expression
            val expr1 : String = ctx.expression(0).accept(this);
            val expr2 : String = ctx.expression(1).accept(this);
            val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
                MiniKotlinLexer.MULT -> "mul$";
                MiniKotlinLexer.DIV -> "div$";
                MiniKotlinLexer.MOD -> "mod$";
                else -> assert(false).toString();
            }
            val ci = cn++;
            return "/*b MulDivExpr*/"+$$"(c$$$ci) -> $$op($$expr1, $$expr2, c$$$ci)"+"/*e MulDivExpr*/";
        }
        override fun visitEqualityExpr(ctx: EqualityExprContext): String {
            // expression (EQ | NEQ) expression
            val expr1 : String = ctx.expression(0).accept(this);
            val expr2 : String = ctx.expression(1).accept(this);
            val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
                MiniKotlinLexer.EQ -> "eq$";
                MiniKotlinLexer.NEQ -> "neq$";
                else -> assert(false).toString();
            }
            val ci = cn++;
            return "/*b EqualityExpr*/"+$$"(c$$$ci) -> $$op($$expr1, $$expr2, c$$$ci)"+"/*e EqualityExpr*/";
        }
        override fun visitComparisonExpr(ctx: ComparisonExprContext): String {
            // expression (LT | GT | LE | GE) expression
            val expr1 : String = ctx.expression(0).accept(this);
            val expr2 : String = ctx.expression(1).accept(this);
            val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
                MiniKotlinLexer.LT -> "lt$";
                MiniKotlinLexer.GT -> "gt$";
                MiniKotlinLexer.LE -> "le$";
                MiniKotlinLexer.GE -> "ge$";
                else -> assert(false).toString();
            }
            val ci = cn++;
            return "/*b ComparisonExpr*/"+$$"(c$$$ci) -> $$op($$expr1, $$expr2, c$$$ci)"+"/*e ComparisonExpr*/";
        }
        override fun visitAddSubExpr(ctx: AddSubExprContext): String {
            // expression (PLUS | MINUS) expression
            val expr1 : String = ctx.expression(0).accept(this);
            val expr2 : String = ctx.expression(1).accept(this);
            val op : String = when ((ctx.getChild(1) as TerminalNode).symbol.type) {
                MiniKotlinLexer.PLUS -> "add$";
                MiniKotlinLexer.MINUS -> "sub$";
                else -> assert(false).toString();
            }
            val ci = cn++;
            return "/*b AddSubExpr*/"+$$"(c$$$ci) -> $$op($$expr1, $$expr2, c$$$ci)"+"/*e AddSubExpr*/";
        }
        override fun visitOrExpr(ctx: OrExprContext): String {
            // expression OR expression
            val expr1 : String = ctx.expression(0).accept(this);
            val expr2 : String = ctx.expression(1).accept(this);
            val ci = cn++;
            return "/*b OrExpr*/"+$$"(c$$$ci) -> or$($$expr1, $$expr2, c$$$ci)"+"/*e OrExpr*/";
        }
        override fun visitAndExpr(ctx: AndExprContext): String {
            // expression AND expression
            val expr1 : String = ctx.expression(0).accept(this);
            val expr2 : String = ctx.expression(1).accept(this);
            val ci = cn++;
            return "/*b AndExpr*/"+$$"(c$$$ci) -> and$($$expr1, $$expr2, c$$$ci)"+"/*e AndExpr*/";
        }
        override fun visitNotExpr(ctx: NotExprContext): String {
            // NOT expression
            val expr : String = ctx.expression().accept(this);
            val ci = cn++;
            return "/*b NotExpr*/"+$$"(c$$$ci) -> not$($$expr, c$$$ci)"+"/*e NotExpr*/";
        }
        // TODO fix
        override fun visitParenExpr(ctx: ParenExprContext): String { return "/*b ParenExpr*/"+visitChildren(ctx)+"/*e ParenExpr*/"; }

        override fun visitTerminal(node: TerminalNode): String {
            if (node.symbol.type == -1) // EOF
                return "/*EOF*/"
            return "/*b*/"+node.text+"/*e*/";
        }
        override fun visitIntLiteral(ctx: IntLiteralContext): String {
            val ci = cn++;
            return "/*b Int*/"+$$"(c$$$ci) -> c$$$ci.accept($${ctx.INTEGER_LITERAL().symbol.text})"+"/*e Int*/";
        }
        override fun visitStringLiteral(ctx: StringLiteralContext): String {
            return "/*b String*/"+ctx.STRING_LITERAL().symbol.text+"/*e String*/"; // TODO
        }
        override fun visitBoolLiteral(ctx: BoolLiteralContext): String {
            return "/*b Bool*/"+ctx.BOOLEAN_LITERAL().symbol.text+"/*e Bool*/"; // TODO
        }
        override fun visitIdentifierExpr(ctx: IdentifierExprContext): String {
            val ci = cn++;
            return "/*b IdentifierExpr*/"+$$"(c$$$ci) -> c$$$ci.accept($${ctx.IDENTIFIER().symbol.text})"+"/*e IdentifierExpr*/";
        }

        override fun visitArgumentList(ctx: ArgumentListContext): String { return "/*b ArgumentList*/"+visitChildren(ctx)+"/*e ArgumentList*/"; }
    }

}
