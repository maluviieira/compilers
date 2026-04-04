package pt.up.fe.comp2026.analysis.visitors;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.Kind;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2026.analysis.AnalysisVisitor;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmKind;

public class StmtVisitor extends AnalysisVisitor {

    private TypeUtils typeUtils;
    private MethodSymbol currentMethod;

    @Override
    protected void buildVisitor() {
        addVisit(JmmKind.METHOD_DECL, this::visitMethodDecl);

        addVisit(JmmKind.IF_STMT, this::visitIfWhileStmt);
        addVisit(JmmKind.WHILE_STMT, this::visitIfWhileStmt);
        addVisit(JmmKind.FOR_STMT, this::visitForStmt);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        // Initialize TypeUtils for the current method context
        typeUtils = TypeUtils.with(table);
        var signature = typeUtils.getMethodDeclSignature(method);
        var currentMethodOpt = table.getMethod(signature);
        currentMethodOpt.ifPresent(methodSymbol -> {
            this.currentMethod = methodSymbol;
        });

        return null;
    }

    private Void visitIfWhileStmt(JmmNode jmmNode, SymbolTable table) {
        JmmNode conditionNode = jmmNode.getChild(0);
        JmmType condType = typeUtils.getExprType(conditionNode);

        if (condType == null || !areTypesCompatible(JmmPrimitiveType.BOOLEAN, condType)) {
            String typeName = condType != null ? condType.toString() : "unknown";
            String message = String.format("Condition in %s must be boolean, got %s", jmmNode.getKind(), typeName);

            int line = jmmNode.hasAttribute("line") ? Integer.parseInt(jmmNode.get("line")) : -1;
            int col = jmmNode.hasAttribute("col") ? Integer.parseInt(jmmNode.get("col")) : -1;
            addReport(Report.newError(
                    Stage.SEMANTIC,
                    line,
                    col,
                    message,
                    null
            ));
        }

        return null;
    }

    private Void visitForStmt(JmmNode jmmNode, SymbolTable table) {
        JmmNode initNode = jmmNode.getChild(0);
        JmmNode conditionNode = jmmNode.getChild(1);
        JmmNode updateNode = jmmNode.getChild(2);

        // Verificação da condição
        if (!conditionNode.getKind().equals("EmptyNode")) {
            JmmType condType = typeUtils.getExprType(conditionNode);
            if (condType == null || !areTypesCompatible(JmmPrimitiveType.BOOLEAN, condType)) {
                addSemanticError(jmmNode, "For loop condition must evaluate to a boolean.");
            }
        }

        // Verificação de tipos em init
        if (!initNode.getKind().equals("EmptyNode")) {
            String varName = initNode.get("name");
            JmmNode exprNode = initNode.getChild(0);
            JmmType exprType = typeUtils.getExprType(exprNode);
            JmmType varType = getVariableType(varName, table);
            if (varType != null && exprType != null && !areTypesCompatible(varType, exprType)) {
                addSemanticError(initNode, "Type mismatch in for init assignment: cannot assign " + exprType + " to " + varType);
            }
        }

        // Verificação de tipos em update
        if (!updateNode.getKind().equals("EmptyNode")) {
            if (updateNode.hasAttribute("name")) {
                String varName = updateNode.get("name");
                JmmNode exprNode = updateNode.getChild(0);
                JmmType exprType = typeUtils.getExprType(exprNode);
                JmmType varType = getVariableType(varName, table);
                if (varType != null && exprType != null && !areTypesCompatible(varType, exprType)) {
                    addSemanticError(updateNode, "Type mismatch in for update assignment: cannot assign " + exprType + " to " + varType);
                }
            }
        }

        return null;
    }

    private JmmType getVariableType(String varName, SymbolTable table) {
        JmmType varType = null;
        var field = table.getField(varName);
        if (field.isPresent()) {
            varType = field.get().type();
        }
        if (varType == null && currentMethod != null) {
            var local = currentMethod.getLocalVariable(varName);
            if (local.isPresent()) {
                varType = local.get().type();
            }
        }
        if (varType == null && currentMethod != null) {
            var param = currentMethod.getParameter(varName);
            if (param.isPresent()) {
                varType = param.get().type();
            }
        }
        return varType;
    }

    private void addSemanticError(JmmNode node, String message) {
        int line = node.hasAttribute("line") ? Integer.parseInt(node.get("line")) : -1;
        int col = node.hasAttribute("col") ? Integer.parseInt(node.get("col")) : -1;

        addReport(Report.newError(
                Stage.SEMANTIC,
                line,
                col,
                message,
                null
        ));
    }

    /**
     * Check if two types are compatible for assignment.
     */
    private boolean areTypesCompatible(JmmType targetType, JmmType sourceType) {
        if (targetType == null || sourceType == null) {
            return true; // Can't check, allow it
        }
        
        // Exact match
        if (targetType.equals(sourceType)) {
            return true;
        }
        
        // If both are arrays, check if base types match
        if (targetType.isArray() && sourceType.isArray()) {
            // Both are arrays - recursively check item types
            return areTypesCompatible(targetType.asArray().itemType(), sourceType.asArray().itemType());
        }
        
        return false;
    }
}