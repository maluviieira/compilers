package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;

import java.util.ArrayList;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

public class BranchEliminationVisitor extends AJmmVisitor<Void, Void> {
    private boolean modified = false;

    public boolean isModified() {
        return modified;
    }

    @Override
    protected void buildVisitor() {
    }

    @Override
    public Void visit(JmmNode node, Void data) {
        if (IF_STMT.check(node)) {
            var condition = node.getChild(0);
            if (BOOL_LITERAL.check(condition)) {
                String val = condition.getOptional("value").orElse("true");
                boolean isTrue = !val.equals("false");
                var thenBody = node.getChild(1);
                if (isTrue) {
                    node.replace(thenBody);
                } else {
                    if (node.getNumChildren() > 2) {
                        var elseBody = node.getChild(2);
                        node.replace(elseBody);
                    } else {
                        node.delete();
                    }
                }
                modified = true;
                return null;
            }
        }
        var children = new ArrayList<>(node.getChildren());
        for (var child : children) {
            visit(child, data);
        }
        return null;
    }
}
