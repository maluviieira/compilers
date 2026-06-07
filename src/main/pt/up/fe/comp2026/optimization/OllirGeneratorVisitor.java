package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.utils.Attributes;
import pt.up.fe.comp2026.ast.AccessType;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmAttributes;
import pt.up.fe.specs.util.utilities.StringLines;

import java.util.List;
import java.util.stream.Collectors;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Generates OLLIR code from JmmNodes that are not expressions.
 */
public class OllirGeneratorVisitor extends AJmmVisitor<Void, String> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";
    private final String NL = "\n";
    private final String L_BRACKET = " {\n";
    private final String R_BRACKET = "}\n";


    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;


    private final OllirExprGeneratorVisitor exprVisitor;

    private MethodSymbol currentMethod;

    public OllirGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = TypeUtils.with(table);
        this.ollirTypes = new OptUtils(types);
        exprVisitor = new OllirExprGeneratorVisitor(table, ollirTypes);
        currentMethod = null;
    }


    @Override
    protected void buildVisitor() {

        addVisit(PROGRAM, this::visitProgram);
        addVisit(PACKAGE_DECL, this::visitPackageDecl);
        addVisit(IMPORT_DECL, this::visitImportDecl);
        addVisit(CLASS_DECL, this::visitClass);
        addVisit(VAR_DECL, this::simpleVarDecl);
        addVisit(METHOD_PARAM, this::visitParam);
        addVisit(METHOD_DECL, this::visitMethodDecl);
        addVisit(RETURN_STMT, this::visitReturn);
        addVisit(ASSIGN_STMT, this::visitAssignStmt);
        addVisit(ARRAY_ASSIGN_STMT, this::visitArrayAssignStmt);
        addVisit(EXPR_STMT, this::visitExprStmt);
        addVisit(IF_STMT, this::visitIfStmt);
        addVisit(WHILE_STMT, this::visitWhileStmt);
        addVisit(FOR_STMT, this::visitForStmt);
        addVisit(COMPOUND_STMT, this::visitCompoundStmt);
    }


    private String simpleVarDecl(JmmNode varDecl, Void unused) {
        return ollirTypes.sanitizeId(varDecl.get("name")) + ollirTypes.toOllirType(varDecl.getObject("typeNode", JmmNode.class)) + ";";
    }

    private String visitParam(JmmNode varDecl, Void unused) {
        return ollirTypes.sanitizeId(varDecl.get("name")) + ollirTypes.toOllirType(varDecl.getObject("typeNode", JmmNode.class));
    }



    private String visitPackageDecl(JmmNode packageDecl, Void unused) {
        return "package " + String.join(".", packageDecl.getObjectAsList("path", String.class)) + ";\n";
    }

    private String visitImportDecl(JmmNode importDecl, Void unused) {
        // IMPORT_DECL is not output to OLLIR, it's already processed by the symbol table
        return "";
    }


    private String visitAssignStmt(JmmNode node, Void unused) {
        var rhs = exprVisitor.visit(node.getChild(0));

        var varName = node.get(JmmAttributes.ASSIGN_STMT.VAR);

        // Look up the variable's declared type from the symbol table
        JmmType varType = null;
        if (currentMethod != null) {
            for (var p : currentMethod.parameters()) {
                if (p.name().equals(varName)) {
                    varType = p.type();
                    break;
                }
            }
            if (varType == null) {
                var local = currentMethod.getLocalVariable(varName);
                if (local.isPresent()) {
                    varType = local.get().type();
                }
            }
        }
        if (varType == null) {
            var field = table.getField(varName);
            if (field.isPresent()) {
                varType = field.get().type();
            }
        }
        if (varType == null) {
            varType = types.getExprType(node.getChild(0));
        }

        String typeString = ollirTypes.toOllirType(varType);

        var code = new StringBuilder();
        code.append(rhs.getComputation());

        boolean isField = false;
        if (currentMethod != null) {
            boolean isParam = currentMethod.parameters().stream()
                    .anyMatch(p -> p.name().equals(varName));
            boolean isLocal = currentMethod.getLocalVariable(varName).isPresent();
            isField = !isParam && !isLocal && table.getField(varName).isPresent();
        } else {
            isField = table.getField(varName).isPresent();
        }
        if (isField) {
            String thisRef = "this." + table.getClassName();
            code.append("putfield(").append(thisRef).append(", ")
                    .append(ollirTypes.sanitizeId(varName)).append(typeString)
                    .append(", ").append(rhs.getCode())
                    .append(")").append(typeString).append(END_STMT);
        } else {
            var varCode = ollirTypes.sanitizeId(varName) + typeString;
            code.append(varCode).append(SPACE)
                    .append(ASSIGN).append(typeString).append(SPACE)
                    .append(rhs.getCode())
                    .append(END_STMT);
        }

        return code.toString();
    }

    private String visitArrayAssignStmt(JmmNode node, Void unused) {
        // Get array, index, and value expressions
        var arrayNode = node.getObject(JmmAttributes.ARRAY_ASSIGN_STMT.ARR, JmmNode.class);
        var indexNode = node.getObject(JmmAttributes.ARRAY_ASSIGN_STMT.IDX, JmmNode.class);
        var valueNode = node.getObject(JmmAttributes.ARRAY_ASSIGN_STMT.VAL, JmmNode.class);
        
        var arrayExpr = exprVisitor.visit(arrayNode);
        var indexExpr = exprVisitor.visit(indexNode);
        var valueExpr = exprVisitor.visit(valueNode);
        
        // Build computation
        StringBuilder code = new StringBuilder();
        code.append(arrayExpr.getComputation());
        code.append(indexExpr.getComputation());
        code.append(valueExpr.getComputation());
        
        // Array assignment: array[index].Type :=.Type value;
        JmmType elementType = types.getExprType(valueNode);
        String ollirElementType = ollirTypes.toOllirType(elementType);
        
        // For array access, we need just the variable name without type
        String arrayCode = arrayExpr.getCode();
        String arrayNameOnly = arrayCode.substring(0, arrayCode.indexOf('.'));
        
        code.append(arrayNameOnly).append("[").append(indexExpr.getCode()).append("]")
                .append(ollirElementType)
                .append(SPACE).append(ASSIGN).append(ollirElementType).append(SPACE)
                .append(valueExpr.getCode()).append(END_STMT);
        
        return code.toString();
    }

    private String visitReturn(JmmNode node, Void unused) {
        JmmType retType = currentMethod.returnType();

        StringBuilder code = new StringBuilder();

        if (node.getNumChildren() > 0) {
            var expr = exprVisitor.visit(node.getChild(0));
            code.append(expr.getComputation());
            code.append("ret");
            code.append(ollirTypes.toOllirType(retType));
            code.append(SPACE);
            code.append(expr.getCode());
        } else {
            code.append("ret");
            code.append(ollirTypes.toOllirType(retType));
        }
        code.append(END_STMT);

        return code.toString();
    }

    private String visitExprStmt(JmmNode node, Void unused) {
        var expr = exprVisitor.visit(node.getChild(0));

        StringBuilder code = new StringBuilder();
        code.append(expr.getComputation());

        return code.toString();
    }

    private String visitIfStmt(JmmNode node, Void unused) {
        var condResult = exprVisitor.visit(node.getChild(0));

        String thenLabel = ollirTypes.nextLabel();
        String elseLabel = ollirTypes.nextLabel();
        String endLabel = ollirTypes.nextLabel();

        StringBuilder code = new StringBuilder();
        code.append(condResult.getComputation());

        code.append("if(").append(condResult.getCode()).append(") goto ").append(thenLabel).append(";\n");

        if (node.getNumChildren() > 2) {
            code.append("goto ").append(elseLabel).append(";\n");
            code.append(thenLabel).append(":\n");
            code.append(visit(node.getChild(1)));
            code.append("goto ").append(endLabel).append(";\n");
            code.append(elseLabel).append(":\n");
            code.append(visit(node.getChild(2)));
        } else {
            code.append("goto ").append(endLabel).append(";\n");
            code.append(thenLabel).append(":\n");
            code.append(visit(node.getChild(1)));
        }

        code.append(endLabel).append(":\n");

        return code.toString();
    }

    private String visitWhileStmt(JmmNode node, Void unused) {
        String condLabel = ollirTypes.nextLabel();
        String bodyLabel = ollirTypes.nextLabel();
        String endLabel = ollirTypes.nextLabel();

        StringBuilder code = new StringBuilder();

        code.append(condLabel).append(":\n");
        var condResult = exprVisitor.visit(node.getChild(0));
        code.append(condResult.getComputation());
        code.append("if(").append(condResult.getCode()).append(") goto ").append(bodyLabel).append(";\n");
        code.append("goto ").append(endLabel).append(";\n");

        code.append(bodyLabel).append(":\n");
        code.append(visit(node.getChild(1)));
        code.append("goto ").append(condLabel).append(";\n");

        code.append(endLabel).append(":\n");

        return code.toString();
    }

    private String visitForStmt(JmmNode node, Void unused) {
        var children = node.getChildren();
        int numChildren = children.size();

        // Last child is always the body
        int idx = 0;

        // Optional: forInit (FOR_INIT kind)
        JmmNode initNode = null;
        if (idx < numChildren - 1 && children.get(idx).getKind() == FOR_INIT) {
            initNode = children.get(idx);
            idx++;
        }

        // Optional: condition (expr node - not FOR_INIT, not FOR_UPDATE, not the body)
        JmmNode condNode = null;
        if (idx < numChildren - 1 && children.get(idx).getKind() != FOR_UPDATE) {
            condNode = children.get(idx);
            idx++;
        }

        // Optional: forUpdate (FOR_UPDATE kind)
        JmmNode updateNode = null;
        if (idx < numChildren - 1 && children.get(idx).getKind() == FOR_UPDATE) {
            updateNode = children.get(idx);
        }

        // Body is always the last child
        JmmNode bodyNode = children.get(numChildren - 1);

        StringBuilder code = new StringBuilder();

        if (initNode != null) {
            code.append(genForAssignment(initNode));
        }

        String condLabel = ollirTypes.nextLabel();
        String bodyLabel = ollirTypes.nextLabel();
        String endLabel = ollirTypes.nextLabel();

        code.append(condLabel).append(":\n");

        if (condNode != null) {
            var condResult = exprVisitor.visit(condNode);
            code.append(condResult.getComputation());
            code.append("if(").append(condResult.getCode()).append(") goto ").append(bodyLabel).append(";\n");
        }
        code.append("goto ").append(endLabel).append(";\n");

        code.append(bodyLabel).append(":\n");
        code.append(visit(bodyNode));
        if (updateNode != null) {
            code.append(genForAssignment(updateNode));
        }
        code.append("goto ").append(condLabel).append(";\n");

        code.append(endLabel).append(":\n");

        return code.toString();
    }

    private String genForAssignment(JmmNode node) {
        if (!node.hasAttribute("name")) {
            var expr = exprVisitor.visit(node);
            return expr.getComputation();
        }

        var varName = node.get("name");
        var rhs = exprVisitor.visit(node.getChild(0));

        JmmType varType = null;
        if (currentMethod != null) {
            for (var p : currentMethod.parameters()) {
                if (p.name().equals(varName)) {
                    varType = p.type();
                    break;
                }
            }
            if (varType == null) {
                var local = currentMethod.getLocalVariable(varName);
                if (local.isPresent()) {
                    varType = local.get().type();
                }
            }
        }
        if (varType == null) {
            var field = table.getField(varName);
            if (field.isPresent()) {
                varType = field.get().type();
            }
        }
        if (varType == null) {
            varType = types.getExprType(node.getChild(0));
        }

        String typeString = ollirTypes.toOllirType(varType);

        StringBuilder code = new StringBuilder();
        code.append(rhs.getComputation());

        boolean isField = table.getField(varName).isPresent();
        if (isField) {
            String thisRef = "this." + table.getClassName();
            code.append("putfield(").append(thisRef).append(", ")
                    .append(ollirTypes.sanitizeId(varName)).append(typeString)
                    .append(", ").append(rhs.getCode())
                    .append(")").append(typeString).append(END_STMT);
        } else {
            var varCode = ollirTypes.sanitizeId(varName) + typeString;
            code.append(varCode).append(SPACE)
                    .append(ASSIGN).append(typeString).append(SPACE)
                    .append(rhs.getCode())
                    .append(END_STMT);
        }

        return code.toString();
    }

    private String visitCompoundStmt(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();
        for (var child : node.getChildren()) {
            code.append(visit(child));
        }
        return code.toString();
    }

    private String visitMethodDecl(JmmNode node, Void unused) {

        currentMethod = table.getMethod(TypeUtils.with(table).getMethodDeclSignature(node)).orElseThrow();
        exprVisitor.setCurrentMethod(currentMethod);

        StringBuilder code = new StringBuilder(".method ");

        // Add visibility modifier (may not be set for package-private methods)
        var visibility = node.getOptional(JmmAttributes.METHOD_DECL.VISIBILITY).orElse("");
        if (!visibility.isEmpty() && !visibility.equals("public")) {
            code.append(visibility).append(" ");
        } else if (visibility.equals("public")) {
            code.append("public ");
        }

        if (node.getBoolean(JmmAttributes.METHOD_DECL.IS_STATIC, false)) {
            code.append("static ");
        }

        // name
        var name = ollirTypes.sanitizeId(node.get("methodName"));
        code.append(name);

        // params - collect all parameters (may be in a PARAMETER_LIST child or directly)
        List<JmmNode> paramNodes;
        var paramListChildren = node.getChildren(PARAMETER_LIST);
        if (!paramListChildren.isEmpty()) {
            paramNodes = paramListChildren.getFirst().getChildren(METHOD_PARAM);
        } else {
            paramNodes = node.getChildren(METHOD_PARAM);
        }
        var paramsCode = paramNodes.stream()
                .map(this::visit)
                .collect(Collectors.joining(", "));
        code.append("(" + paramsCode + ")");

        // type
        var retType = ollirTypes.toOllirType(currentMethod.returnType());//table.getReturnType(node.get("name")));
        code.append(retType);
        code.append(L_BRACKET);

        var stmts = node.getChildren(STMT);
        if (!stmts.isEmpty()) {
            // rest of its children stmts
            var stmtsCode = stmts.stream().map(this::visit).collect(Collectors.joining("\n   ", "   ", ""));
            code.append(stmtsCode);
        }

        if (stmts.isEmpty() || !endsWithReturn(stmts.get(stmts.size() - 1))) {
            if (currentMethod.returnType().equals(JmmPrimitiveType.VOID)) {
                code.append("\n   ret.V;");
            }
        }

        code.append(R_BRACKET);
        code.append(NL);

        currentMethod = null;

        return code.toString();
    }

    private String visitClass(JmmNode node, Void unused) {

        StringBuilder code = new StringBuilder();

        code.append(NL);
        code.append(table.getClassName());
        
        // Add extends clause
        var superClass = table.getSuper() != null ? table.getSuper() : "Object";
        code.append(" extends ");
        code.append(superClass);

        code.append(L_BRACKET);
        code.append(NL);
        code.append(NL);

        // Generate field declarations
        for (var field : table.getFields()) {
            code.append("   .field ");
            code.append(ollirTypes.sanitizeId(field.name()));
            code.append(ollirTypes.toOllirType(field.type()));
            code.append(END_STMT);
        }
        
        if (!table.getFields().isEmpty()) {
            code.append(NL);
        }

        code.append(buildConstructor());
        code.append(NL);

        // Collect all METHOD_DECL nodes from all CLASS_BODY children
        var classBodies = node.getChildren(CLASS_BODY);
        for (var classBody : classBodies) {
            var methodNodes = classBody.getChildren(METHOD_DECL);
            for (var child : methodNodes) {
                var result = visit(child);
                code.append(result);
            }
        }

        code.append(R_BRACKET);

        return code.toString();
    }

    private String buildConstructor() {
        var superClass = table.getSuper() != null ? table.getSuper() : "Object";
        return """
                .construct "<init>"().V {
                    invokespecial(this.%s, "<init>" "%s").V;
                }
                """.formatted(superClass, superClass);
    }

    /**
     * Check if a statement ends with a return (recursively checking control flow statements)
     */
    private boolean endsWithReturn(JmmNode stmt) {
        if (stmt == null) {
            return false;
        }
        
        var kind = stmt.getKind();
        
        // Direct return statement
        if (kind.equals(RETURN_STMT)) {
            return true;
        }
        
        // If statement: both branches must end with return
        if (kind.equals(IF_STMT)) {
            var children = stmt.getChildren();
            if (children.size() < 2) return false;
            
            // Check then branch
            if (!endsWithReturn(children.get(1))) {
                return false;
            }
            
            // If there's an else, check it too. If no else, not all paths return
            if (children.size() >= 3) {
                return endsWithReturn(children.get(2));
            }
            
            return false;
        }
        
        // While/For: they may exit early, so can't guarantee return
        if (kind.equals(WHILE_STMT) || kind.equals(FOR_STMT)) {
            return false;
        }
        
        // Compound statement: check if last child ends with return
        if (kind.equals(COMPOUND_STMT)) {
            var children = stmt.getChildren();
            if (children.isEmpty()) return false;
            return endsWithReturn(children.get(children.size() - 1));
        }
        
        return false;
    }

    private String visitProgram(JmmNode node, Void unused) {

        StringBuilder code = new StringBuilder();

        // First, add package declaration
        var packageDecl = node.getChildren(PACKAGE_DECL).stream().findFirst();
        if (packageDecl.isPresent()) {
            code.append(visit(packageDecl.get()));
        }
        
        // Then add imports
        for (var importStr : table.getImports()) {
            code.append("import ").append(importStr).append(";\n");
        }
        
        code.append("\n");

        // Finally add all other nodes (class, methods, etc.)
        node.getChildren().stream()
            .filter(child -> !child.getKind().equals(PACKAGE_DECL) 
                         && !child.getKind().equals(IMPORT_DECL))
            .map(this::visit)
            .forEach(code::append);

        return code.toString();
    }

    /**
     * Default visitor. Visits every child node and return an empty string.
     *
     * @param node
     * @param unused
     * @return
     */
    private String defaultVisit(JmmNode node, Void unused) {

        for (var child : node.getChildren()) {
            visit(child);
        }

        return "";
    }
}
