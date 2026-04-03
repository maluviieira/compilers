package pt.up.fe.comp2026.analysis.visitors;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.analysis.AnalysisVisitor;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

/**
 * Verification pass to check if all variables used in the code have been declared.
 */
public class UndeclaredVariablePass extends AnalysisVisitor {

    private MethodSymbol currentMethod;

    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.METHOD_DECL, this::visitMethodDecl);
        addVisit(JmmKind.VAR_REF_EXPR, this::visitVarRefExpr);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        // Set current method for context
        var signature = TypeUtils.with(table).getMethodDeclSignature(method);
        currentMethod = table.getMethod(signature).orElse(null);

        // Continue visiting children
        return null;
    }

    private Void visitVarRefExpr(JmmNode varRefExpr, SymbolTable table) {
        String varRefName = varRefExpr.get("name");

        // Check if it's a parameter of current method
        if (currentMethod != null && currentMethod.getParameter(varRefName).isPresent()) {
            return null;
        }

        // Check if it's a local variable of current method
        if (currentMethod != null && currentMethod.getLocalVariable(varRefName).isPresent()) {
            return null;
        }

        // Check if it's a field of the class
        if (table.getField(varRefName).isPresent()) {
            return null;
        }

        // Not found - create error report
        var message = String.format("Variable '%s' does not exist.", varRefName);
        addReport(Report.newError(
            Stage.SEMANTIC,
            NodeUtils.getLine(varRefExpr),
            NodeUtils.getColumn(varRefExpr),
            message,
            null
        ));

        return null;
    }
}

