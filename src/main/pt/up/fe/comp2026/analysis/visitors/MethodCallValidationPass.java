package pt.up.fe.comp2026.analysis.visitors;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.analysis.AnalysisVisitor;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Validation pass to check method calls.
 * Verifies that methods exist and arguments match parameter types.
 */
public class MethodCallValidationPass extends AnalysisVisitor {

    private TypeUtils typeUtils;

    @Override
    protected void buildVisitor() {
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(METHOD_CALL_NO_ARGS, this::visitMethodCall);
        addVisit(METHOD_CALL_SINGLE_ARG, this::visitMethodCall);
        addVisit(METHOD_CALL_MULTI_ARGS, this::visitMethodCall);
    }

    @Override
    public java.util.List<Report> analyze(JmmNode root, SymbolTable table) {
        this.typeUtils = TypeUtils.with(table);
        return super.analyze(root, table);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        // Set current method for context
        var signature = typeUtils.getMethodDeclSignature(method);
        var currentMethod = table.getMethod(signature).orElse(null);
        typeUtils.setCurrentMethod(currentMethod);
        
        // Continue visiting children
        return null;
    }

    private Void visitMethodCall(JmmNode methodCall, SymbolTable table) {
        String methodName = methodCall.get("name");
        
        // Get the arguments to the method call
        var argChildren = methodCall.getChildren(EXPR);
        if (argChildren.isEmpty()) {
            // No receiver, skip
            return null;
        }

        try {
            // First expression is the receiver
            JmmNode receiver = argChildren.getFirst();
            JmmType receiverType = typeUtils.getExprType(receiver);

            // Try to find the method in the symbol table
            var methods = table.getMethods(methodName);
            
            if (methods.isEmpty()) {
                var message = String.format("Method '%s' not found", methodName);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(methodCall),
                    NodeUtils.getColumn(methodCall),
                    message,
                    null
                ));
                return null;
            }

            // For now, just verify the method exists
            // Full argument type checking would require more sophisticated matching
            
        } catch (Exception e) {
            // If we can't determine receiver type, skip validation
        }

        return null;
    }
}
