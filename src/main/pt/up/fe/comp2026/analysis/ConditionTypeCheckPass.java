package pt.up.fe.comp2026.analysis;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2026.ast.TypeUtils;

/**
 * Analysis pass to check that if and while conditions are boolean.
 */
public class ConditionTypeCheckPass extends AnalysisVisitorWithTable {

    public ConditionTypeCheckPass(SymbolTable table) {
        super(table);
    }

    @Override
    public Void visitIfStmt(JmmNode node) {
        // The condition is the first child
        JmmNode condition = node.getChildren().get(0);
        var condType = getTypes().getExprType(condition);
        if (!condType.equals(TypeUtils.booleanType())) {
            addReport(newError(condition, "If condition must be boolean"));
        }
        return super.visitIfStmt(node);
    }

    @Override
    public Void visitWhileStmt(JmmNode node) {
        // The condition is the first child
        JmmNode condition = node.getChildren().get(0);
        var condType = getTypes().getExprType(condition);
        if (!condType.equals(TypeUtils.booleanType())) {
            addReport(newError(condition, "While condition must be boolean"));
        }
        return super.visitWhileStmt(node);
    }
}