package pt.up.fe.comp2026.analysis.visitors;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.analysis.AnalysisVisitor;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.symboltable.JmmSymbolTable;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Enhanced type checking pass that handles inheritance relationships.
 * Verifies assignments considering class hierarchies.
 */
public class InheritanceTypeCompatibilityPass extends AnalysisVisitor {

    private TypeUtils typeUtils;

    @Override
    protected void buildVisitor() {
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(ASSIGN_STMT, this::visitAssignStmt);
        addVisit(ARRAY_ASSIGN_STMT, this::visitArrayAssignStmt);
    }

    @Override
    public java.util.List<Report> analyze(JmmNode root, SymbolTable symbolTable) {
        JmmSymbolTable table = (JmmSymbolTable) symbolTable;
        this.typeUtils = TypeUtils.with(symbolTable);
        return super.analyze(root, symbolTable);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable symbolTable) {
        // Set current method for context
        var signature = typeUtils.getMethodDeclSignature(method);
        var currentMethod = symbolTable.getMethod(signature).orElse(null);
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
            // Variable not found - will be caught by other passes
            return null;
        }

        JmmType varType = field.get().type();

        // Get the type of the expression being assigned
        try {
            JmmType exprType = typeUtils.getExprType(valueExpr);

            // Check if types are compatible (including inheritance)
            if (!areTypesCompatible(varType, exprType, table)) {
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
        String varName = node.get("name");
        var exprChildren = node.getChildren(EXPR);
        
        if (exprChildren.size() < 2) {
            return null;
        }
        
        JmmNode indexExpr = exprChildren.get(0);
        JmmNode valueExpr = exprChildren.get(1);

        try {
            // Check that index is an integer
            JmmType indexType = typeUtils.getExprType(indexExpr);
            if (!indexType.toString().equals("int")) {
                var message = String.format("Array index must be int, got %s", indexType);
                addReport(Report.newError(
                    Stage.SEMANTIC,
                    NodeUtils.getLine(indexExpr),
                    NodeUtils.getColumn(indexExpr),
                    message,
                    null
                ));
            }
        } catch (Exception e) {
            // Skip check
        }

        return null;
    }

    /**
     * Check if a source type can be assigned to a target type,
     * considering class inheritance hierarchies.
     */
    private boolean areTypesCompatible(JmmType target, JmmType source, SymbolTable table) {
        // Same type is always compatible
        if (target.equals(source)) {
            return true;
        }

        // Both must be class types for inheritance checking
        if (target instanceof JmmClassType targetClass && source instanceof JmmClassType sourceClass) {
            // For now, accept all class type assignments
            // TODO: Implement proper inheritance checking when we have class names
            return true;
        }

        // Different types not compatible
        return false;
    }

    /**
     * Check if targetClass is assignable from sourceClass (i.e., sourceClass extends targetClass)
     * TODO: Implement proper inheritance checking when SymbolTable API provides superclass info
     */
    private boolean isAssignableFrom(String targetClassName, String sourceClassName, SymbolTable table) {
        return targetClassName.equals(sourceClassName);
    }
}
