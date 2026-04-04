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

        // Check if this VAR_REF_EXPR is a receiver of a method call (N.zero() case)
        var parent = varRefExpr.getParent();
        if (parent != null && isMethodCall(parent)) {
            // Check if this is the first child (the receiver)
            var children = parent.getChildren();
            if (!children.isEmpty() && children.get(0) == varRefExpr) {
                // This is a receiver, it could be a class name - don't report error
                return null;
            }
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
    
    private boolean isMethodCall(JmmNode node) {
        return JmmKind.METHOD_CALL_NO_ARGS.check(node) ||
               JmmKind.METHOD_CALL_SINGLE_ARG.check(node) ||
               JmmKind.METHOD_CALL_MULTI_ARGS.check(node);
    }
}

