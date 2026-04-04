package pt.up.fe.comp2026.analysis;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;

import java.util.List;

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
        addVisit(RELATIONAL_EXPR, this::visitBinaryExpr);
        addVisit(EQUALITY_EXPR, this::visitBinaryExpr);
        addVisit(LOGICAL_AND_EXPR, this::visitBinaryExpr);
        addVisit(LOGICAL_OR_EXPR, this::visitBinaryExpr);
        addVisit(UNARY_PLUS_EXPR, this::visitUnaryExpr);
        addVisit(UNARY_MINUS_EXPR, this::visitUnaryExpr);
        addVisit(PRE_INCREMENT_EXPR, this::visitUnaryExpr);
        addVisit(PRE_DECREMENT_EXPR, this::visitUnaryExpr);
        addVisit(NEW_INT_ARRAY_WITH_INIT, this::visitArrayInitializer);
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
        
        // Get the type of the variable being assigned to
        JmmType varType = null;
        
        // Check if it's a field
        var field = table.getField(varName);
        if (field.isPresent()) {
            varType = field.get().type();
        }
        
        // Check if it's a local variable
        if (varType == null && currentMethod != null) {
            var localVar = currentMethod.getLocalVariable(varName);
            if (localVar.isPresent()) {
                varType = localVar.get().type();
            }
        }
        
        // Check if it's a parameter
        if (varType == null && currentMethod != null) {
            var param = currentMethod.getParameter(varName);
            if (param.isPresent()) {
                varType = param.get().type();
            }
        }
        
        if (varType == null) {
            // Variable not found - will be caught by UndeclaredVariablePass
            return null;
        }

        // Get the expression being assigned (direct child, not wrapped in EXPR)
        JmmNode valueExpr = node.getChild(0);
        if (valueExpr == null) {
            return null;
        }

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
        
        // Get children - check both EXPR wrapper and direct children
        List<JmmNode> children = node.getChildren(EXPR);
        if (children.size() < 2) {
            // Try getting direct children for relational/equality/logical expressions
            children = node.getChildren();
        }
        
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

    private Void visitUnaryExpr(JmmNode node, SymbolTable table) {
        String operator = node.get("op");
        
        // Get the inner operand
        JmmNode inner = node.getChild(0);
        if (inner == null) {
            return null;
        }

        try {
            JmmType innerType = typeUtils.getExprType(inner);

            // Unary +, -, ++, -- require int operand
            if (!typeUtils.areTypesCompatible(JmmPrimitiveType.INT, innerType)) {
                var message = String.format(
                    "Incompatible operand for operation '%s': %s (expected int)", 
                    operator, innerType);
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

    private Void visitArrayInitializer(JmmNode node, SymbolTable table) {
        List<JmmNode> elements = node.getChildren(EXPR);
        
        // validate each element is int
        for (JmmNode element : elements) {
            try {
                JmmType elementType = typeUtils.getExprType(element);

                if (!elementType.equals(JmmPrimitiveType.INT)) {
                    var message = String.format(
                        "Array initializer element has type %s, expected int", 
                        elementType);
                    addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(element),
                        NodeUtils.getColumn(element),
                        message,
                        null
                    ));
                }
            } catch (Exception e) {
                // if we can't determine the type, skip the check
            }
        }
        
        return null;
    }
}

