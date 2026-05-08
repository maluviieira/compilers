package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;

import java.util.ArrayList;
import java.util.List;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

public class DeadCodeEliminationVisitor extends AJmmVisitor<Void, Void> {
    private boolean modified = false;
    private final SymbolTable symbolTable;

    public DeadCodeEliminationVisitor(SymbolTable symbolTable) {
        this.symbolTable = symbolTable;
    }

    public boolean isModified() {
        return modified;
    }

    private boolean isField(String varName) {
        return symbolTable != null && symbolTable.getField(varName).isPresent();
    }

    @Override
    protected void buildVisitor() {
    }

    @Override
    public Void visit(JmmNode node, Void data) {
        var kind = node.getKind();

        if (kind.equals(METHOD_DECL) || kind.equals(COMPOUND_STMT)) {
            var stmts = new ArrayList<>(node.getChildren());
            for (int i = 0; i < stmts.size(); i++) {
                var child = stmts.get(i);
                if (ASSIGN_STMT.check(child)) {
                    String varName = child.get("var");
                    if (isField(varName)) {
                        continue;
                    }
                    if (!isVariableUsedAfter(child, stmts, i + 1, varName)
                            && !isVariableUsedInParentSiblings(node, varName)) {
                        if (hasSideEffectRhs(child)) {
                            replaceAssignWithExprStmt(child);
                        } else {
                            child.delete();
                        }
                        modified = true;
                    }
                } else if (ARRAY_ASSIGN_STMT.check(child)) {
                    handleArrayAssign(child, stmts, i, node);
                }
            }
            var children = new ArrayList<>(node.getChildren());
            for (var child : children) {
                visit(child, data);
            }
            return null;
        }

        var children = new ArrayList<>(node.getChildren());
        for (var child : children) {
            visit(child, data);
        }
        return null;
    }

    private boolean isVariableUsedInParentSiblings(JmmNode block, String varName) {
        var current = block.getParent();
        while (current != null) {
            var siblings = new ArrayList<>(current.getChildren());
            int selfIdx = siblings.indexOf(block);
            if (selfIdx >= 0) {
                for (int j = selfIdx + 1; j < siblings.size(); j++) {
                    if (containsReadOfVariable(siblings.get(j), varName)) {
                        return true;
                    }
                }
            }
            block = current;
            current = current.getParent();
        }
        return false;
    }

    private boolean isVariableUsedAfter(JmmNode currentStmt, List<JmmNode> stmts, int startIndex, String varName) {
        for (int j = startIndex; j < stmts.size(); j++) {
            var stmt = stmts.get(j);
            if (containsReadOfVariable(stmt, varName)) {
                return true;
            }
            if (isAssignTo(stmt, varName)) {
                return false;
            }
        }
        return false;
    }

    private boolean isAssignTo(JmmNode node, String varName) {
        if (!ASSIGN_STMT.check(node)) return false;
        return node.get("var").equals(varName);
    }

    private boolean containsReadOfVariable(JmmNode node, String varName) {
        if (VAR_REF_EXPR.check(node)) {
            if (node.get("name").equals(varName)) {
                var parent = node.getParent();
                if (parent != null && ASSIGN_STMT.check(parent)) {
                    if (parent.getChild(0) == node) {
                        return true;
                    }
                    return true;
                }
                return true;
            }
            return false;
        }
        for (var child : node.getChildren()) {
            if (containsReadOfVariable(child, varName)) {
                return true;
            }
        }
        if (ARRAY_ASSIGN_STMT.check(node)) {
            try {
                var arrNode = node.getObject("arr", JmmNode.class);
                if (arrNode != null && containsReadOfVariable(arrNode, varName)) {
                    return true;
                }
            } catch (Exception e) {
            }
            try {
                var idxNode = node.getObject("idx", JmmNode.class);
                if (idxNode != null && containsReadOfVariable(idxNode, varName)) {
                    return true;
                }
            } catch (Exception e) {
            }
            try {
                var valNode = node.getObject("val", JmmNode.class);
                if (valNode != null && containsReadOfVariable(valNode, varName)) {
                    return true;
                }
            } catch (Exception e) {
            }
        }
        return false;
    }

    private boolean isParameter(String varName, JmmNode scope) {
        var current = scope;
        while (current != null) {
            if (METHOD_DECL.check(current)) {
                for (var child : current.getChildren()) {
                    if (PARAMETER_LIST.check(child)) {
                        for (var param : child.getChildren()) {
                            if (METHOD_PARAM.check(param) && param.get("name").equals(varName)) {
                                return true;
                            }
                        }
                    }
                }
                return false;
            }
            current = current.getParent();
        }
        return false;
    }

    private void handleArrayAssign(JmmNode child, List<JmmNode> stmts, int idx, JmmNode block) {
        JmmNode arrNode;
        try {
            arrNode = child.getObject("arr", JmmNode.class);
        } catch (Exception e) {
            return;
        }
        if (arrNode == null) return;
        String arrayVar = arrNode.get("name");
        if (isField(arrayVar)) return;
        if (isParameter(arrayVar, block)) return;
        if (isVariableUsedAfter(child, stmts, idx + 1, arrayVar)
                || isVariableUsedInParentSiblings(block, arrayVar)) {
            return;
        }
        boolean hasSideEffect = false;
        try {
            var valNode = child.getObject("val", JmmNode.class);
            if (valNode != null && containsMethodCall(valNode)) {
                hasSideEffect = true;
            }
        } catch (Exception e) {
        }
        if (!hasSideEffect) {
            try {
                var idxNode = child.getObject("idx", JmmNode.class);
                if (idxNode != null && containsMethodCall(idxNode)) {
                    hasSideEffect = true;
                }
            } catch (Exception e) {
            }
        }
        if (hasSideEffect) {
            replaceArrayAssignWithExprStmt(child);
        } else {
            child.delete();
        }
        modified = true;
    }

    private void replaceArrayAssignWithExprStmt(JmmNode arrayAssign) {
        try {
            var valNode = arrayAssign.getObject("val", JmmNode.class);
            var exprStmt = new JmmNodeImpl(EXPR_STMT);
            exprStmt.add(valNode);
            arrayAssign.replace(exprStmt);
        } catch (Exception e) {
        }
    }

    private boolean hasSideEffectRhs(JmmNode assignStmt) {
        var rhs = assignStmt.getChild(0);
        return containsMethodCall(rhs);
    }

    private boolean containsMethodCall(JmmNode node) {
        var kind = node.getKind();
        if (kind.equals(IMPLICIT_METHOD_CALL_NO_ARGS) ||
            kind.equals(IMPLICIT_METHOD_CALL_SINGLE_ARG) ||
            kind.equals(IMPLICIT_METHOD_CALL) ||
            kind.equals(METHOD_CALL_NO_ARGS) ||
            kind.equals(METHOD_CALL_SINGLE_ARG) ||
            kind.equals(METHOD_CALL_MULTI_ARGS)) {
            return true;
        }
        for (var child : node.getChildren()) {
            if (containsMethodCall(child)) {
                return true;
            }
        }
        return false;
    }

    private void replaceAssignWithExprStmt(JmmNode assignStmt) {
        var rhs = assignStmt.getChild(0);
        assignStmt.removeChild(0);
        var exprStmt = new JmmNodeImpl(EXPR_STMT);
        exprStmt.add(rhs);
        assignStmt.replace(exprStmt);
    }
}
