package pt.up.fe.comp2026.analysis;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Type checking pass to verify type compatibility in assignments and operations.
 */
public class TypeCheckingPass extends AnalysisVisitor {

    private TypeUtils typeUtils;
    private MethodSymbol currentMethod;

    @Override
    protected void buildVisitor() {
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(ASSIGN_STMT, this::visitAssignStmt);
        addVisit(BINARY_EXPR, this::visitBinaryExpr);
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

    private Void visitAssignStmt(JmmNode node, SymbolTable table) {
        String varName = node.get("var");
        var exprChildren = node.getChildren(EXPR);
        
        if (exprChildren.isEmpty()) {
            return null;
        }
        
        JmmNode valueExpr = exprChildren.getFirst();

        // Get the type of the variable being assigned to
        var field = table.getField(varName);
        if (field.isEmpty()) {
            // Variable not found - will be caught by IdentifierVerificationPass
            return null;
        }

        JmmType varType = field.get().type();

        // Get the type of the expression being assigned
        try {
            JmmType exprType = typeUtils.getExprType(valueExpr);

            // Check if types are compatible
            if (!typeUtils.areTypesCompatible(varType, exprType)) {
                var message = String.format("Type mismatch in assignment: cannot assign %s to %s", 
                    exprType, varType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    message,
                    null
                ));
            }
        } catch (Exception e) {
            // If we can't determine the type, we skip the check
        }

        return null;
    }

    private Void visitBinaryExpr(JmmNode node, SymbolTable table) {
        String operator = node.get("op");
        var children = node.getChildren(EXPR);
        
        if (children.size() < 2) {
            return null;
        }

        JmmNode left = children.get(0);
        JmmNode right = children.get(1);

        try {
            JmmType leftType = typeUtils.getExprType(left);
            JmmType rightType = typeUtils.getExprType(right);

            // Check if operands are compatible for this operator
            if (!typeUtils.areBinaryOperandsCompatible(operator, leftType, rightType)) {
                var message = String.format(
                    "Incompatible operands for operation '%s': %s and %s", 
                    operator, leftType, rightType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    message,
                    null
                ));
            }
        } catch (Exception e) {
            // If we can't determine the types, we skip the check
        }

        return null;
    }
}

