package pt.up.fe.comp2026.analysis.visitors;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.analysis.AnalysisVisitor;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;

import java.util.List;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Type checking pass to verify type compatibility in assignments and operations.
 * Uses the current TypeUtils API (from calls branch).
 */
public class TypeCheckingPass extends AnalysisVisitor {

    private TypeUtils typeUtils;
    private MethodSymbol currentMethod;
    private JmmNode currentMethodNode;

    @Override
    protected void buildVisitor() {
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(ASSIGN_STMT, this::visitAssignStmt);
        addVisit(ARRAY_ASSIGN_STMT, this::visitArrayAssignStmt);
        addVisit(RETURN_STMT, this::visitReturnStmt);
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
        addVisit(ARRAY_ACCESS, this::visitArrayAccess);
        addVisit(ARRAY_LENGTH, this::visitArrayLength);
        addVisit(NEW_INT_ARRAY, this::visitNewIntArray);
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
        currentMethodNode = method;
        
        // Check that non-void methods have a return statement on all paths
        if (currentMethod != null && !currentMethod.returnType().equals(JmmPrimitiveType.VOID)) {
            if (!hasReturnOnAllPaths(method)) {
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(method),
                    NodeUtils.getColumn(method),
                    "Method '" + currentMethod.name() + "' must return a value on all code paths",
                    null
                ));
            }
        }
        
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
            JmmType exprType = typeUtils.getExprType(valueExpr, currentMethodNode);

            // Check if types are compatible
            if (!areTypesCompatible(varType, exprType)) {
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

    private Void visitArrayAssignStmt(JmmNode node, SymbolTable table) {
        // array assignment: arr[idx] = val
        
        // validate that arr is an array and idx is int (same as array access)
        List<JmmNode> children = node.getChildren();
        
        if (children.size() >= 2) {
            JmmNode arrayExpr = children.get(0);
            JmmNode indexExpr = children.get(1);
            
            try {
                JmmType arrayType = typeUtils.getExprType(arrayExpr, currentMethodNode);

                if (!arrayType.isArray()) {
                    var message = String.format(
                        "Cannot access array index on non-array type: %s", 
                        arrayType);
                    addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(node),
                        NodeUtils.getColumn(node),
                        message,
                        null
                    ));
                }
            } catch (Exception e) {
                // skip
            }
            
            try {
                JmmType indexType = typeUtils.getExprType(indexExpr, currentMethodNode);

                if (!indexType.equals(JmmPrimitiveType.INT)) {
                    var message = String.format(
                        "Array index must be of type int, got %s", 
                        indexType);
                    addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(indexExpr),
                        NodeUtils.getColumn(indexExpr),
                        message,
                        null
                    ));
                }
            } catch (Exception e) {
                // skip
            }
        }
        
        // also validate that the value being assigned is compatible with the array element type
        if (children.size() >= 3) {
            JmmNode arrayExpr = children.get(0);
            JmmNode valueExpr = children.get(2);
            
            try {
                JmmType arrayType = typeUtils.getExprType(arrayExpr, currentMethodNode);
                
                if (arrayType.isArray()) {
                    JmmType elementType = arrayType.asArray().itemType();
                    JmmType valueType = typeUtils.getExprType(valueExpr, currentMethodNode);
                    
                    if (!areTypesCompatible(elementType, valueType)) {
                        var message = String.format(
                            "Type mismatch in array assignment: cannot assign %s to array element type %s", 
                            valueType, elementType);
                        addReport(Report.newError(
                            Stage.SEMANTIC,
                            NodeUtils.getLine(valueExpr),
                            NodeUtils.getColumn(valueExpr),
                            message,
                            null
                        ));
                    }
                }
            } catch (Exception e) {
                // skip
            }
        }
        
        return null;
    }

    private Void visitReturnStmt(JmmNode node, SymbolTable table) {
        // get the current method's return type
        if (currentMethod == null) {
            return null;
        }
        
        JmmType returnType = currentMethod.returnType();
        
        // check if this return statement has an expression
        List<JmmNode> children = node.getChildren();
        
        if (children.isEmpty()) {
            // no return value - check that the method returns void
            if (!returnType.equals(JmmPrimitiveType.VOID)) {
                var message = String.format(
                    "Missing return value: method returns %s, not void", 
                    returnType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    message,
                    null
                ));
            }
        } else {
            // has a return value - check type compatibility
            JmmNode returnExpr = children.get(0);
            
            try {
                JmmType exprType = typeUtils.getExprType(returnExpr, currentMethodNode);
                
                if (!areTypesCompatible(returnType, exprType)) {
                    var message = String.format(
                        "Type mismatch in return: cannot return %s when method returns %s", 
                        exprType, returnType);
                    addReport(Report.newError(
                        Stage.SEMANTIC,
                        NodeUtils.getLine(returnExpr),
                        NodeUtils.getColumn(returnExpr),
                        message,
                        null
                    ));
                }
            } catch (Exception e) {
                // skip
            }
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
            JmmType leftType = typeUtils.getExprType(left, currentMethodNode);
            JmmType rightType = typeUtils.getExprType(right, currentMethodNode);

            // Check if operands are compatible for this operator
            if (!areBinaryOperandsCompatible(operator, leftType, rightType)) {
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
            // skip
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
            JmmType innerType = typeUtils.getExprType(inner, currentMethodNode);

            // Unary +, -, ++, -- require int operand
            if (!areTypesCompatible(JmmPrimitiveType.INT, innerType)) {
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
            // skip
        }

        return null;
    }

    private Void visitArrayInitializer(JmmNode node, SymbolTable table) {
        List<JmmNode> elements = node.getChildren(EXPR);
        
        // validate each element is int
        for (JmmNode element : elements) {
            try {
                JmmType elementType = typeUtils.getExprType(element, currentMethodNode);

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
                // skip
            }
        }
        
        return null;
    }

    private Void visitArrayAccess(JmmNode node, SymbolTable table) {
        // get the array being accessed (first child)
        JmmNode arrayExpr = node.getChild(0);
        
        try {
            JmmType arrayType = typeUtils.getExprType(arrayExpr, currentMethodNode);
            
            // check that the array is an array
            if (!arrayType.isArray()) {
                var message = String.format(
                    "Cannot access array index on non-array type: %s", 
                    arrayType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    message,
                    null
                ));
            }
        } catch (Exception e) {
            // skip
        }
        
        // get the index expression (second child)
        JmmNode indexExpr = node.getChild(1);
        
        try {
            JmmType indexType = typeUtils.getExprType(indexExpr, currentMethodNode);
            
            // check that the index is int
            if (!indexType.equals(JmmPrimitiveType.INT)) {
                var message = String.format(
                    "Array index must be of type int, got %s", 
                    indexType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(indexExpr),
                    NodeUtils.getColumn(indexExpr),
                    message,
                    null
                ));
            }
        } catch (Exception e) {
            // skip
        }
        
        return null;
    }

    private Void visitArrayLength(JmmNode node, SymbolTable table) {
        // get the object being accessed for .length
        JmmNode objectExpr = node.getChild(0);
        
        try {
            JmmType objectType = typeUtils.getExprType(objectExpr, currentMethodNode);
            
            // check that .length is only accessed on array types
            if (!objectType.isArray()) {
                var message = String.format(
                    "Cannot access length property on non-array type: %s", 
                    objectType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(node),
                    NodeUtils.getColumn(node),
                    message,
                    null
                ));
            }
        } catch (Exception e) {
            // skip
        }
        
        return null;
    }

    private Void visitNewIntArray(JmmNode node, SymbolTable table) {
        // get the size expression
        JmmNode sizeExpr = node.getChild(0);
        
        try {
            JmmType sizeType = typeUtils.getExprType(sizeExpr, currentMethodNode);

            if (!sizeType.equals(JmmPrimitiveType.INT)) {
                var message = String.format(
                    "Array size must be of type int, got %s", 
                    sizeType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(sizeExpr),
                    NodeUtils.getColumn(sizeExpr),
                    message,
                    null
                ));
            }
        } catch (Exception e) {
            // skip
        }
        
        return null;
    }

    /**
     * Check if two types are compatible for assignment.
     * targetType = sourceType is valid if they are:
     * - The same type
     * - Both compatible numeric types (not applicable here - we're strict)
     */
    private boolean areTypesCompatible(JmmType targetType, JmmType sourceType) {
        return typeUtils.areTypesCompatible(targetType, sourceType);
    }

    /**
     * Check if operands are compatible for a given operator.
     */
    private boolean areBinaryOperandsCompatible(String operator, JmmType leftType, JmmType rightType) {
        if (leftType == null || rightType == null) {
            return true; // Can't check
        }
        
        return switch (operator) {
            // Arithmetic operators require int operands
            case "+", "-", "*", "/", "%" -> 
                leftType.equals(JmmPrimitiveType.INT) && rightType.equals(JmmPrimitiveType.INT);
            
            // Comparison operators require int operands
            case "<", ">", "<=", ">=" -> 
                leftType.equals(JmmPrimitiveType.INT) && rightType.equals(JmmPrimitiveType.INT);
            
            // Logical operators require boolean operands
            case "&&", "||" -> 
                leftType.equals(JmmPrimitiveType.BOOLEAN) && rightType.equals(JmmPrimitiveType.BOOLEAN);
            
            // Equality operators work on same types
            case "==", "!=" -> areTypesCompatible(leftType, rightType);
            
            default -> false;
        };
    }

    /**
     * Check if a method has a return statement on all code paths.
     * Simple heuristic: if method body contains a return statement at the top level or 
     * in all branches of if statements, we consider it safe.
     */
    private boolean hasReturnOnAllPaths(JmmNode methodNode) {
        // Get the method body - children after the return type node
        var children = methodNode.getChildren();
        
        // Find the first statement node (after method parameters and return type)
        for (var child : children) {
            if (child.getKind().toString().contains("STMT")) {
                if (containsReturn(child)) {
                    return true;
                }
            }
        }
        
        return false;
    }

    /**
     * Recursively check if a node contains a return statement on all paths.
     */
    private boolean containsReturn(JmmNode node) {
        if (node == null) {
            return false;
        }
        
        var kind = node.getKind().toString();
        
        // Direct return statement
        if (kind.equals("RETURN_STMT")) {
            return true;
        }
        
        // If we have an if-else, both branches must have returns
        if (kind.contains("IF")) {
            var children = node.getChildren();
            if (children.size() >= 2) {
                // Check if statement (children.get(0) is condition, children.get(1) is then block)
                boolean thenHasReturn = containsReturn(children.get(1));
                
                // Check else block if it exists (children.get(2))
                if (children.size() >= 3) {
                    boolean elseHasReturn = containsReturn(children.get(2));
                    return thenHasReturn && elseHasReturn;
                }
                
                // No else - only one path has return
                return false;
            }
        }
        
        // For blocks or other statement containers, check all children
        if (kind.contains("BODY") || kind.equals("STMT_LIST")) {
            var children = node.getChildren();
            for (var child : children) {
                if (containsReturn(child)) {
                    return true;
                }
            }
        }
        
        return false;
    }
}
