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

class MiniKotlinCompiler : MiniKotlinBaseVisitor<String>() {

    fun compile(program: ProgramContext, className: String = "MiniProgram"): String {
        var prog : String = program.accept<String>(MiniKotlinStrVisitor()).prependIndent("    ");
        prog = $$"""
public class $$className {
    // $ is allowed in Java, but not in MiniKotlin.
    public static final Continuation<Void> plug$ = (v) -> {};
    public static void println(Object a) { System.out.println(a); } // temporary
    
    $$prog
}
        """.trimIndent();
        File("build/out.java").writeText(prog);
        prog = prog.replace("/\\*[a-zA-z ]*\\*/".toRegex(), "");
        File("build/out_clean.java").writeText(prog);
        return prog;
    }

    class MiniKotlinStrVisitor : MiniKotlinBaseVisitor<String>() {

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
            val block : String = ctx.block().accept(this);
            if (name == "main") plist_text = "String[] args$";
            return "\n/*b FD*/"+"public static "+type+" "+name+"("+plist_text+")\n"+block+"/*e FD*/";
        }

        override fun visitType(ctx: TypeContext): String {
            val type : String = when ((ctx.getChild(0) as TerminalNode).symbol.type) {
                MiniKotlinLexer.INT_TYPE -> "int";
                MiniKotlinLexer.BOOLEAN_TYPE -> "boolean";
                MiniKotlinLexer.STRING_TYPE -> "String";
                MiniKotlinLexer.UNIT_TYPE -> "void";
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

        override fun visitVariableDeclaration(ctx: VariableDeclarationContext): String {
            // VAR IDENTIFIER COLON type ASSIGN expression
            val type : String = ctx.type().accept(this);
            val name : String = ctx.IDENTIFIER().text;
            val expr : String = ctx.expression().accept(this);
            return "/*b VD*/"+type+" "+name+" = "+expr+"/*e VD*/";
        }

        override fun visitStatement(ctx: StatementContext): String {
            val semicolon = (ctx.ifStatement() == null && ctx.whileStatement() == null);
            return "/*b Statement*/"+visitChildren(ctx)+(if (semicolon) ";" else "")+"/*e Statement*/"+"\n";
        }

        override fun visitProgram(ctx: ProgramContext): String { return "/*b Program*/"+visitChildren(ctx)+"/*e Program*/\n"; }
        override fun visitParameterList(ctx: ParameterListContext): String { return "/*b ParameterList*/"+visitChildren(ctx)+"/*e ParameterList*/"; }
        override fun visitBlock(ctx: BlockContext): String { return "\n/*b Block*/"+visitChildren(ctx)+"/*e Block*/\n"; }
        override fun visitVariableAssignment(ctx: VariableAssignmentContext): String { return "/*b VariableAssignment*/"+visitChildren(ctx)+"/*e VariableAssignment*/"; }
        override fun visitIfStatement(ctx: IfStatementContext): String { return "/*b IfStatement*/"+visitChildren(ctx)+"/*e IfStatement*/"; }
        override fun visitWhileStatement(ctx: WhileStatementContext): String { return "/*b WhileStatement*/"+visitChildren(ctx)+"/*e WhileStatement*/"; }
        override fun visitReturnStatement(ctx: ReturnStatementContext): String { return "/*b ReturnStatement*/"+visitChildren(ctx)+"/*e ReturnStatement*/"; }
        override fun visitAndExpr(ctx: AndExprContext): String { return "/*b AndExpr*/"+visitChildren(ctx)+"/*e AndExpr*/"; }
        override fun visitFunctionCallExpr(ctx: FunctionCallExprContext): String { return "/*b FunctionCallExpr*/"+visitChildren(ctx)+"/*e FunctionCallExpr*/"; }
        override fun visitMulDivExpr(ctx: MulDivExprContext): String { return "/*b MulDivExpr*/"+visitChildren(ctx)+"/*e MulDivExpr*/"; }
        override fun visitEqualityExpr(ctx: EqualityExprContext): String { return "/*b EqualityExpr*/"+visitChildren(ctx)+"/*e EqualityExpr*/"; }
        override fun visitComparisonExpr(ctx: ComparisonExprContext): String { return "/*b ComparisonExpr*/"+visitChildren(ctx)+"/*e ComparisonExpr*/"; }
        override fun visitPrimaryExpr(ctx: PrimaryExprContext): String { return "/*b PrimaryExpr*/"+visitChildren(ctx)+"/*e PrimaryExpr*/"; }
        override fun visitNotExpr(ctx: NotExprContext): String { return "/*b NotExpr*/"+visitChildren(ctx)+"/*e NotExpr*/"; }
        override fun visitAddSubExpr(ctx: AddSubExprContext): String { return "/*b AddSubExpr*/"+visitChildren(ctx)+"/*e AddSubExpr*/"; }
        override fun visitOrExpr(ctx: OrExprContext): String { return "/*b OrExpr*/"+visitChildren(ctx)+"/*e OrExpr*/"; }
        override fun visitParenExpr(ctx: ParenExprContext): String { return "/*b ParenExpr*/"+visitChildren(ctx)+"/*e ParenExpr*/"; }

        override fun visitTerminal(node: TerminalNode): String {
            if (node.symbol.type == -1) // EOF
                return "/*EOF*/"
            return "/*b*/"+node.text+"/*e*/";
        }
        override fun visitIntLiteral(ctx: IntLiteralContext): String {
            return "/*b IntLiteral*/"+ctx.INTEGER_LITERAL().symbol.text+"/*e IntLiteral*/";
        }
        override fun visitStringLiteral(ctx: StringLiteralContext): String {
            return "/*b StringLiteral*/"+ctx.STRING_LITERAL().symbol.text+"/*e StringLiteral*/";
        }
        override fun visitBoolLiteral(ctx: BoolLiteralContext): String {
            return "/*b BoolLiteral*/"+ctx.BOOLEAN_LITERAL().symbol.text+"/*e BoolLiteral*/";
        }
        override fun visitIdentifierExpr(ctx: IdentifierExprContext): String {
            return "/*b IdentifierExpr*/"+ctx.IDENTIFIER().symbol.text+"/*e IdentifierExpr*/";
        }

        override fun visitArgumentList(ctx: ArgumentListContext): String { return "/*b ArgumentList*/"+visitChildren(ctx)+"/*e ArgumentList*/"; }
    }

}
