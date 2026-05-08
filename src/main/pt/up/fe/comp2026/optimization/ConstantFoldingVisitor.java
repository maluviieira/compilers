package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;

import java.util.ArrayList;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

public class ConstantFoldingVisitor extends AJmmVisitor<Void, Void> {
    private boolean modified = false;

    public boolean isModified() {
        return modified;
    }

    @Override
    protected void buildVisitor() {
    }

    @Override
    public Void visit(JmmNode node, Void data) {
        var children = new ArrayList<>(node.getChildren());
        for (var child : children) {
            visit(child, data);
        }
        tryFold(node);
        return null;
    }

    private void tryFold(JmmNode node) {
        if (BINARY_EXPR.check(node)) {
            foldBinaryExpr(node);
        } else if (RELATIONAL_EXPR.check(node) || EQUALITY_EXPR.check(node)) {
            foldRelationalExpr(node);
        } else if (LOGICAL_AND_EXPR.check(node)) {
            foldLogicalAnd(node);
        } else if (LOGICAL_OR_EXPR.check(node)) {
            foldLogicalOr(node);
        } else if (NOT_EXPR.check(node)) {
            foldNotExpr(node);
        } else if (UNARY_MINUS_EXPR.check(node)) {
            foldUnaryMinus(node);
        }
    }

    private void foldBinaryExpr(JmmNode node) {
        var children = node.getChildren();
        if (children.size() < 2) return;
        var left = children.get(0);
        var right = children.get(1);
        if (!INTEGER_LITERAL.check(left) || !INTEGER_LITERAL.check(right)) return;
        String op = node.get("op");
        int l = Integer.parseInt(left.get("value"));
        int r = Integer.parseInt(right.get("value"));
        Integer result = switch (op) {
            case "+" -> l + r;
            case "-" -> l - r;
            case "*" -> l * r;
            case "/" -> l / r;
            default -> null;
        };
        if (result == null) return;
        replaceWithIntLiteral(node, result);
    }

    private void foldRelationalExpr(JmmNode node) {
        var children = node.getChildren();
        if (children.size() < 2) return;
        var left = children.get(0);
        var right = children.get(1);
        if (!INTEGER_LITERAL.check(left) || !INTEGER_LITERAL.check(right)) return;
        String op = node.get("op");
        int l = Integer.parseInt(left.get("value"));
        int r = Integer.parseInt(right.get("value"));
        Boolean result = switch (op) {
            case "<" -> l < r;
            case ">" -> l > r;
            case "<=" -> l <= r;
            case ">=" -> l >= r;
            case "==" -> l == r;
            case "!=" -> l != r;
            default -> null;
        };
        if (result == null) return;
        replaceWithBoolLiteral(node, result);
    }

    private void foldLogicalAnd(JmmNode node) {
        var children = node.getChildren();
        if (children.size() < 2) return;
        var left = children.get(0);
        var right = children.get(1);
        Boolean lVal = toBool(left);
        Boolean rVal = toBool(right);
        if (lVal == null || rVal == null) return;
        replaceWithBoolLiteral(node, lVal && rVal);
    }

    private void foldLogicalOr(JmmNode node) {
        var children = node.getChildren();
        if (children.size() < 2) return;
        var left = children.get(0);
        var right = children.get(1);
        Boolean lVal = toBool(left);
        Boolean rVal = toBool(right);
        if (lVal == null || rVal == null) return;
        replaceWithBoolLiteral(node, lVal || rVal);
    }

    private void foldNotExpr(JmmNode node) {
        var children = node.getChildren();
        if (children.isEmpty()) return;
        var inner = children.get(0);
        Boolean val = toBool(inner);
        if (val == null) return;
        replaceWithBoolLiteral(node, !val);
    }

    private void foldUnaryMinus(JmmNode node) {
        var children = node.getChildren();
        if (children.isEmpty()) return;
        var inner = children.get(0);
        if (!INTEGER_LITERAL.check(inner)) return;
        int val = Integer.parseInt(inner.get("value"));
        replaceWithIntLiteral(node, -val);
    }

    private Boolean toBool(JmmNode node) {
        if (BOOL_LITERAL.check(node)) {
            String val = node.getOptional("value").orElse("true");
            return !val.equals("false");
        }
        if (INTEGER_LITERAL.check(node)) {
            return Integer.parseInt(node.get("value")) != 0;
        }
        return null;
    }

    private void replaceWithIntLiteral(JmmNode node, int value) {
        var literal = new JmmNodeImpl(INTEGER_LITERAL);
        literal.put("value", String.valueOf(value));
        node.replace(literal);
        modified = true;
    }

    private void replaceWithBoolLiteral(JmmNode node, boolean value) {
        var literal = new JmmNodeImpl(BOOL_LITERAL);
        literal.put("value", value ? "true" : "false");
        node.replace(literal);
        modified = true;
    }
}
