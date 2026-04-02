package pt.up.fe.comp2026.analysis;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Validation pass to ensure 'this' keyword is only used within instance methods.
 */
public class ThisValidationPass extends AnalysisVisitor {

    private MethodSymbol currentMethod;
    private TypeUtils typeUtils;

    @Override
    protected void buildVisitor() {
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(THIS_LITERAL, this::visitThisLiteral);
    }

    @Override
    public java.util.List<Report> analyze(JmmNode root, SymbolTable table) {
        this.typeUtils = TypeUtils.with(table);
        return super.analyze(root, table);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        // Set current method for context
        var signature = typeUtils.getMethodDeclSignature(method);
        currentMethod = table.getMethod(signature).orElse(null);
        typeUtils.setCurrentMethod(currentMethod);
        
        // Continue visiting children
        return null;
    }

    private Void visitThisLiteral(JmmNode thisNode, SymbolTable table) {
        // Check if we're inside a method
        if (currentMethod == null) {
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
