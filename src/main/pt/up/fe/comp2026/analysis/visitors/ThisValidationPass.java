package pt.up.fe.comp2026.analysis.visitors;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.analysis.AnalysisVisitor;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Validation pass to ensure 'this' keyword is only used within instance methods.
 */
public class ThisValidationPass extends AnalysisVisitor {

    private MethodSymbol currentMethod;
    private boolean inFieldInitializer;
    private TypeUtils typeUtils;

    @Override
    protected void buildVisitor() {
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(VAR_DECL, this::visitVarDecl);
        addVisit(THIS_LITERAL, this::visitThisLiteral);
    }

    @Override
    public java.util.List<Report> analyze(JmmNode root, SymbolTable table) {
        this.typeUtils = TypeUtils.with(table);
        this.inFieldInitializer = false;
        return super.analyze(root, table);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        var signature = typeUtils.getMethodDeclSignature(method);
        currentMethod = table.getMethod(signature).orElse(null);
        typeUtils.setCurrentMethod(currentMethod);
        return null;
    }

    private Void visitVarDecl(JmmNode varDecl, SymbolTable table) {
        boolean hasInitializer = !varDecl.getChildren(EXPR).isEmpty();
        if (hasInitializer) {
            inFieldInitializer = true;
        }
        return null;
    }

    private Void visitThisLiteral(JmmNode thisNode, SymbolTable table) {
        if (currentMethod == null && !inFieldInitializer) {
            var message = "'this' can only be used within instance methods";
            addReport(Report.newError(
                Stage.SEMANTIC,
                NodeUtils.getLine(thisNode),
                NodeUtils.getColumn(thisNode),
                message,
                null
            ));
        }
        return null;
    }
}
