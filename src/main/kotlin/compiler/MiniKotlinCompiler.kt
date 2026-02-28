package org.example.compiler

import MiniKotlinBaseVisitor
import MiniKotlinParser.*
import org.antlr.v4.runtime.tree.RuleNode
import org.antlr.v4.runtime.tree.TerminalNode
import java.io.File

class MiniKotlinCompiler : MiniKotlinBaseVisitor<String>() {

    fun compile(program: ProgramContext, className: String = "MiniProgram"): String {
        val prog : String = program.accept<String>(MiniKotlinStrVisitor());
        File("build/out.java").writeText(prog);
        File("build/out_clean.java").writeText(prog.replace("/\\*[a-zA-z ]*\\*/".toRegex(), ""));
        return """
            public class $className {
                // MiniKotlin doesn't have classes, so all the helper functions are here.
                public static class Helper {
                    public static final Continuation<Void> plug = (v) -> {};
                }
                public static void main(String[] args) {
                  Prelude.println("Hi.", Helper.plug);
                  return;
                }
            }
        """.trimIndent();
    }

    class MiniKotlinStrVisitor : MiniKotlinBaseVisitor<String>() {

        override fun aggregateResult(aggregate: String?, nextResult: String): String {
            assert(false); // This should be handled explicitly.
            return aggregate + nextResult;
        }

        override fun visitChildren(node: RuleNode): String {
            var result: String = ""; // Don't override deafault to make sure all code is visited.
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

//            if (result.contains("\n"))
//                result = result.prependIndent(" ");
            return result;
        }

        override fun visitProgram(ctx: ProgramContext): String { return "/*b Program*/"+visitChildren(ctx)+"/*e Program*/\n"; }
        override fun visitFunctionDeclaration(ctx: FunctionDeclarationContext): String { return "/*b FunctionDeclaration*/"+visitChildren(ctx)+"/*e FunctionDeclaration*/"; }
        override fun visitParameterList(ctx: ParameterListContext): String { return "/*b ParameterList*/"+visitChildren(ctx)+"/*e ParameterList*/"; }
        override fun visitParameter(ctx: ParameterContext): String { return "/*b Parameter*/"+visitChildren(ctx)+"/*e Parameter*/"; }
        override fun visitType(ctx: TypeContext): String { return "/*b Type*/"+visitChildren(ctx)+"/*e Type*/"; }
        override fun visitBlock(ctx: BlockContext): String { return "\n/*b Block*/"+visitChildren(ctx)+"/*e Block*/\n"; }
        override fun visitStatement(ctx: StatementContext): String { return "/*b Statement*/"+visitChildren(ctx)+";"+"/*e Statement*/"+"\n"; }
        override fun visitVariableDeclaration(ctx: VariableDeclarationContext): String { return "/*b VariableDeclaration*/"+visitChildren(ctx)+"/*e VariableDeclaration*/"; }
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
            assert(ctx.childCount == 0);
            return "/*b IntLiteral*/"+ctx.INTEGER_LITERAL().symbol.text+"/*e IntLiteral*/";
        }
        override fun visitStringLiteral(ctx: StringLiteralContext): String {
            assert(ctx.childCount == 0);
            return "/*b StringLiteral*/"+ctx.STRING_LITERAL().symbol.text+"/*e StringLiteral*/";
        }
        override fun visitBoolLiteral(ctx: BoolLiteralContext): String {
            assert(ctx.childCount == 0);
            return "/*b BoolLiteral*/"+ctx.BOOLEAN_LITERAL().symbol.text+"/*e BoolLiteral*/";
        }
        override fun visitIdentifierExpr(ctx: IdentifierExprContext): String {
            assert(ctx.childCount == 0);
            return "/*b IdentifierExpr*/"+ctx.IDENTIFIER().symbol.text+"/*e IdentifierExpr*/";
        }

        override fun visitArgumentList(ctx: ArgumentListContext): String { return "/*b ArgumentList*/"+visitChildren(ctx)+"/*e ArgumentList*/"; }
    }

}
