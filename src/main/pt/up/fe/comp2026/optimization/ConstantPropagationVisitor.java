package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

public class ConstantPropagationVisitor extends AJmmVisitor<Void, Void> {
    private boolean modified = false;
    private final Map<String, String> constants = new HashMap<>();
    private final Set<String> modifiedInControlFlow = new HashSet<>();

    public boolean isModified() {
        return modified;
    }

    @Override
    protected void buildVisitor() {
    }

    @Override
    public Void visit(JmmNode node, Void data) {
        var kind = node.getKind();

        if (kind.equals(METHOD_DECL)) {
            constants.clear();
            visitAllChildrenSafe(node, data);
            return null;
        }

        if (kind.equals(ASSIGN_STMT)) {
            visitAllChildrenSafe(node, data);
            JmmNode rhs = node.getChild(0);
            if (INTEGER_LITERAL.check(rhs)) {
                constants.put(node.get("var"), rhs.get("value"));
            } else if (BOOL_LITERAL.check(rhs)) {
                constants.put(node.get("var"), rhs.getOptional("value").orElse("true"));
            } else if (STRING_LITERAL.check(rhs)) {
                constants.put(node.get("var"), rhs.get("value"));
            } else {
                constants.remove(node.get("var"));
            }
            modifiedInControlFlow.add(node.get("var"));
            return null;
        }

        if (kind.equals(VAR_REF_EXPR)) {
            String varName = node.get("name");
            String constValue = constants.get(varName);
            if (constValue != null) {
                var literal = new JmmNodeImpl(INTEGER_LITERAL);
                literal.put("value", constValue);
                node.replace(literal);
                modified = true;
            }
            return null;
        }

        if (kind.equals(IF_STMT) || kind.equals(WHILE_STMT)) {
            var savedConstants = new HashMap<>(constants);
            var savedModified = new HashSet<>(modifiedInControlFlow);
            modifiedInControlFlow.clear();
            visitAllChildrenSafe(node, data);
            constants.clear();
            constants.putAll(savedConstants);
            for (var varName : modifiedInControlFlow) {
                constants.remove(varName);
            }
            modifiedInControlFlow.addAll(savedModified);
            return null;
        }

        visitAllChildrenSafe(node, data);
        return null;
    }

    private void visitAllChildrenSafe(JmmNode node, Void data) {
        var children = new ArrayList<>(node.getChildren());
        for (var child : children) {
            visit(child, data);
        }
    }
}
