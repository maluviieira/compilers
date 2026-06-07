package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.Signature;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmAttributes;
import pt.up.fe.comp2026.symboltable.JmmSymbolTable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

public class OllirExprGeneratorVisitor extends AJmmVisitor<Void, OllirExprResult> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";

    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;

    private MethodSymbol currentMethod;


    public OllirExprGeneratorVisitor(SymbolTable table, OptUtils ollirTypes) {
        this.table = table;
        this.types = TypeUtils.with(table);
        this.ollirTypes = ollirTypes;
        this.currentMethod = null;
    }

    public void setCurrentMethod(MethodSymbol method) {
        this.currentMethod = method;
    }


    @Override
    protected void buildVisitor() {
        addVisit(VAR_REF_EXPR, this::visitVarRef);
        addVisit(BINARY_EXPR, this::visitBinExpr);
        addVisit(INTEGER_LITERAL, this::visitInteger);
        addVisit(BOOL_LITERAL, this::visitBoolLiteral);
        addVisit(NEW_OBJECT, this::visitNewObject);
        addVisit(NEW_OBJECT_WITH_SINGLE_ARG, this::visitNewObjectWithArgs);
        addVisit(NEW_OBJECT_WITH_ARGS, this::visitNewObjectWithArgs);
        addVisit(NEW_INT_ARRAY, this::visitNewIntArray);
        addVisit(NEW_INT_ARRAY_EMPTY, this::visitNewIntArrayEmpty);
        addVisit(NEW_INT_ARRAY_WITH_INIT, this::visitNewIntArrayWithInit);
        addVisit(ARRAY_ACCESS, this::visitArrayAccess);
        addVisit(ARRAY_LENGTH, this::visitArrayLength);
        addVisit(THIS_EXPR, this::visitThisExpr);
        addVisit(PARENTHESIS, this::visitParenthesis);

        addVisit(RELATIONAL_EXPR, this::visitRelationalExpr);
        addVisit(EQUALITY_EXPR, this::visitRelationalExpr);

        addVisit(LOGICAL_AND_EXPR, this::visitLogicalAnd);
        addVisit(LOGICAL_OR_EXPR, this::visitLogicalOr);

        addVisit(NOT_EXPR, this::visitNotExpr);

        addVisit(METHOD_CALL_NO_ARGS, this::visitExplicitMethodCall);
        addVisit(METHOD_CALL_SINGLE_ARG, this::visitExplicitMethodCall);
        addVisit(METHOD_CALL_MULTI_ARGS, this::visitExplicitMethodCall);

        addVisit(IMPLICIT_METHOD_CALL_NO_ARGS, this::visitImplicitMethodCall);
        addVisit(IMPLICIT_METHOD_CALL_SINGLE_ARG, this::visitImplicitMethodCall);
        addVisit(IMPLICIT_METHOD_CALL, this::visitImplicitMethodCall);

        addVisit(UNARY_PLUS_EXPR, this::visitUnaryPlus);
        addVisit(UNARY_MINUS_EXPR, this::visitUnaryMinus);
        addVisit(PRE_INCREMENT_EXPR, this::visitPreIncrement);
        addVisit(PRE_DECREMENT_EXPR, this::visitPreDecrement);
        addVisit(FIELD_ACCESS, this::visitFieldAccess);
    }

    private OllirExprResult visitInteger(JmmNode node, Void unused) {
        var intType = TypeUtils.intType();
        String ollirIntType = ollirTypes.toOllirType(intType);
        String code = node.get("value") + ollirIntType;
        return new OllirExprResult(code);
    }

    private OllirExprResult visitBoolLiteral(JmmNode node, Void unused) {
        var boolType = TypeUtils.boolType();
        String ollirBoolType = ollirTypes.toOllirType(boolType);
        String value = node.hasAttribute("value") ? node.get("value") : "true";
        String numericValue = "true".equals(value) ? "1" : "0";
        String code = numericValue + ollirBoolType;
        return new OllirExprResult(code);
    }

    private OllirExprResult visitBinExpr(JmmNode node, Void unused) {
        var op = node.get("op");

        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();

        computation.append(lhs.getComputation());
        computation.append(rhs.getComputation());

        JmmType resType = types.getExprType(node);
        String resOllirType = ollirTypes.toOllirType(resType);
        String code = ollirTypes.nextTemp() + resOllirType;

        computation.append(code).append(SPACE)
                .append(ASSIGN).append(resOllirType).append(SPACE)
                .append(lhs.getCode()).append(SPACE);

        JmmType type = types.getExprType(node);
        computation.append(op).append(ollirTypes.toOllirType(type)).append(SPACE)
                .append(rhs.getCode()).append(END_STMT);

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitRelationalExpr(JmmNode node, Void unused) {
        var op = node.get("op");
        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();
        computation.append(lhs.getComputation());
        computation.append(rhs.getComputation());

        JmmType resType = types.getExprType(node);
        String resOllirType = ollirTypes.toOllirType(resType);
        String code = ollirTypes.nextTemp() + resOllirType;

        JmmType opType = types.getExprType(node.getChild(0));
        String opOllirType = ollirTypes.toOllirType(opType);

        computation.append(code).append(SPACE)
                .append(ASSIGN).append(resOllirType).append(SPACE)
                .append(lhs.getCode()).append(SPACE)
                .append(op).append(opOllirType).append(SPACE)
                .append(rhs.getCode()).append(END_STMT);

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitLogicalAnd(JmmNode node, Void unused) {
        var left = visit(node.getChild(0));
        var right = visit(node.getChild(1));

        JmmType boolType = TypeUtils.boolType();
        String ollirBool = ollirTypes.toOllirType(boolType);

        StringBuilder computation = new StringBuilder();
        computation.append(left.getComputation());
        computation.append(right.getComputation());

        String resultVar = ollirTypes.nextTemp() + ollirBool;
        String falseLabel = ollirTypes.nextLabel();
        String endLabel = ollirTypes.nextLabel();

        String leftResult = ollirTypes.nextTemp() + ollirBool;
        computation.append(leftResult).append(SPACE).append(ASSIGN).append(ollirBool).append(SPACE)
                .append(left.getCode()).append(END_STMT);
        computation.append("if(").append(leftResult).append(") goto ").append(falseLabel).append(";\n");
        computation.append(resultVar).append(SPACE).append(ASSIGN).append(ollirBool).append(SPACE)
                .append("0").append(ollirBool).append(END_STMT);
        computation.append("goto ").append(endLabel).append(";\n");
        computation.append(falseLabel).append(":\n");
        computation.append(resultVar).append(SPACE).append(ASSIGN).append(ollirBool).append(SPACE)
                .append(right.getCode()).append(END_STMT);
        computation.append(endLabel).append(":\n");

        return new OllirExprResult(resultVar, computation);
    }

    private OllirExprResult visitLogicalOr(JmmNode node, Void unused) {
        var left = visit(node.getChild(0));
        var right = visit(node.getChild(1));

        JmmType boolType = TypeUtils.boolType();
        String ollirBool = ollirTypes.toOllirType(boolType);

        StringBuilder computation = new StringBuilder();
        computation.append(left.getComputation());
        computation.append(right.getComputation());

        String resultVar = ollirTypes.nextTemp() + ollirBool;
        String trueLabel = ollirTypes.nextLabel();
        String endLabel = ollirTypes.nextLabel();

        String leftResult = ollirTypes.nextTemp() + ollirBool;
        computation.append(leftResult).append(SPACE).append(ASSIGN).append(ollirBool).append(SPACE)
                .append(left.getCode()).append(END_STMT);
        computation.append("if(").append(leftResult).append(") goto ").append(trueLabel).append(";\n");
        computation.append(resultVar).append(SPACE).append(ASSIGN).append(ollirBool).append(SPACE)
                .append(right.getCode()).append(END_STMT);
        computation.append("goto ").append(endLabel).append(";\n");
        computation.append(trueLabel).append(":\n");
        computation.append(resultVar).append(SPACE).append(ASSIGN).append(ollirBool).append(SPACE)
                .append("1").append(ollirBool).append(END_STMT);
        computation.append(endLabel).append(":\n");

        return new OllirExprResult(resultVar, computation);
    }

    private OllirExprResult visitNotExpr(JmmNode node, Void unused) {
        var inner = visit(node.getChild(0));

        JmmType boolType = TypeUtils.boolType();
        String ollirBool = ollirTypes.toOllirType(boolType);

        StringBuilder computation = new StringBuilder();
        computation.append(inner.getComputation());

        String code = ollirTypes.nextTemp() + ollirBool;
        computation.append(code).append(SPACE).append(ASSIGN).append(ollirBool).append(SPACE)
                .append("!").append(ollirBool).append(SPACE)
                .append(inner.getCode()).append(END_STMT);

        return new OllirExprResult(code, computation);
    }

    private OllirExprResult visitVarRef(JmmNode node, Void unused) {
        var varName = node.get("name");
        String id = ollirTypes.sanitizeId(varName);
        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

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
            String className = table.getClassName();
            String fieldId = ollirTypes.sanitizeId(varName);
            String tempVarTyped = ollirTypes.nextTemp() + ollirType;
            StringBuilder computation = new StringBuilder();
            computation.append(tempVarTyped).append(SPACE)
                    .append(ASSIGN).append(ollirType).append(SPACE)
                    .append("getfield(this.").append(className).append(", ")
                    .append(fieldId).append(ollirType)
                    .append(")").append(ollirType).append(END_STMT);
            return new OllirExprResult(tempVarTyped, computation);
        }

        String code = id + ollirType;

        return new OllirExprResult(code);
    }

    private List<JmmNode> getExplicitArgs(JmmNode node) {
        var args = new ArrayList<JmmNode>();
        var children = node.getChildren();
        for (int i = 1; i < children.size(); i++) {
            args.add(children.get(i));
        }
        return args;
    }

    private List<JmmNode> getImplicitArgs(JmmNode node) {
        var args = new ArrayList<JmmNode>();
        for (var child : node.getChildren()) {
            args.add(child);
        }
        return args;
    }

    private List<JmmType> resolveParamTypes(JmmNode node) {
        String methodName = node.hasAttribute("methodName") ? node.get("methodName") : node.get("name");

        var args = new ArrayList<JmmType>();
        var argNodes = node.hasAttribute("methodName") ? getImplicitArgs(node) : getExplicitArgs(node);
        for (var argNode : argNodes) {
            try {
                args.add(types.getExprType(argNode));
            } catch (Exception e) {
                return null;
            }
        }

        var signature = new Signature(methodName, args);
        var method = table.getMethod(signature);
        if (method.isPresent()) {
            return method.get().parameters().stream().map(p -> p.type()).toList();
        }

        var methods = table.getMethods(methodName);
        for (var m : methods) {
            if (m.parameters().size() == args.size()) {
                boolean compatible = true;
                for (int i = 0; i < args.size(); i++) {
                    var paramType = m.parameters().get(i).type();
                    var argType = args.get(i);
                    if (!argType.equals(paramType) && !(argType instanceof JmmClassType && paramType instanceof JmmClassType)) {
                        compatible = false;
                        break;
                    }
                }
                if (compatible) {
                    return m.parameters().stream().map(p -> p.type()).toList();
                }
            }
        }

        // Try imported class lookup for receiver-based calls
        if (table instanceof JmmSymbolTable jmmTable) {
            boolean hasReceiver = !node.hasAttribute("methodName") && node.getNumChildren() > 0;
            if (hasReceiver) {
                var receiverNode = node.getChild(0);
                JmmType receiverType = null;
                try {
                    receiverType = types.getExprType(receiverNode);
                } catch (Exception e) { }
                if (receiverType instanceof JmmClassType classType) {
                    var fqn = classType.fullyQualifiedName();
                    var importedTableOpt = jmmTable.getImportedSymbolTable(fqn);
                    if (importedTableOpt.isEmpty()) {
                        var simpleName = classType.name();
                        importedTableOpt = jmmTable.getImportedSymbolTable(simpleName);
                    }
                    if (importedTableOpt.isPresent()) {
                        var importedMethods = importedTableOpt.get().getMethods(methodName);
                        for (var m : importedMethods) {
                            if (m.parameters().size() == args.size()) {
                                return m.parameters().stream().map(p -> p.type()).toList();
                            }
                        }
                    }
                }
            }
        }

        return null;
    }

    private OllirExprResult widenThisType(OllirExprResult argResult, JmmType expectedType) {
        String code = argResult.getCode();
        if (code == null || !code.startsWith("this.")) {
            return argResult;
        }
        String expectedOllirType = ollirTypes.toOllirType(expectedType);
        String expectedTypeName = expectedOllirType.startsWith(".") ? expectedOllirType.substring(1) : expectedOllirType;
        String currentThisType = code.substring("this.".length());
        if (currentThisType.equals(expectedTypeName)) {
            return argResult;
        }
        return new OllirExprResult("this." + expectedTypeName, argResult.getComputation());
    }

    private OllirExprResult visitExplicitMethodCall(JmmNode node, Void unused) {
        var methodName = ollirTypes.sanitizeId(node.get("name"));
        var receiverNode = node.getChild(0);

        JmmType returnType = types.getExprType(node);
        String ollirReturnType = ollirTypes.toOllirType(returnType);

        String invokeOp;
        String receiverCode;
        StringBuilder computation = new StringBuilder();

        boolean isStatic = node.hasAttribute("className");
        if (isStatic) {
            String className = node.getObject("className", String.class);
            invokeOp = "invokestatic";
            receiverCode = className;
        } else {
            invokeOp = "invokevirtual";
            var receiverResult = visit(receiverNode);
            computation.append(receiverResult.getComputation());
            receiverCode = receiverResult.getCode();
        }

        var paramTypes = resolveParamTypes(node);
        var argNodes = getExplicitArgs(node);
        var argResults = new ArrayList<OllirExprResult>();
        for (int i = 0; i < argNodes.size(); i++) {
            var argNode = argNodes.get(i);
            var argResult = visit(argNode);
            if (paramTypes != null && i < paramTypes.size()) {
                argResult = widenThisType(argResult, paramTypes.get(i));
            }
            argResults.add(argResult);
            computation.append(argResult.getComputation());
        }

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirReturnType;

        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirReturnType).append(SPACE)
                .append(invokeOp).append("(")
                .append(receiverCode).append(", \"")
                .append(methodName).append("\"");

        for (var argResult : argResults) {
            computation.append(", ").append(argResult.getCode());
        }

        computation.append(")").append(ollirReturnType).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitImplicitMethodCall(JmmNode node, Void unused) {
        String methodName;
        if (node.hasAttribute("methodName")) {
            methodName = ollirTypes.sanitizeId(node.get("methodName"));
        } else {
            methodName = ollirTypes.sanitizeId(node.get("name"));
        }

        JmmType returnType = types.getExprType(node);
        String ollirReturnType = ollirTypes.toOllirType(returnType);

        String invokeOp;
        String receiverCode;
        StringBuilder computation = new StringBuilder();

        boolean isStatic = node.hasAttribute("className");
        if (isStatic) {
            String className = node.getObject("className", String.class);
            invokeOp = "invokestatic";
            receiverCode = className;
        } else {
            invokeOp = "invokevirtual";
            String className = table.getClassName();
            receiverCode = "this." + className;
        }

        var paramTypes = resolveParamTypes(node);
        var argNodes = getImplicitArgs(node);
        var argResults = new ArrayList<OllirExprResult>();
        for (int i = 0; i < argNodes.size(); i++) {
            var argNode = argNodes.get(i);
            var argResult = visit(argNode);
            if (paramTypes != null && i < paramTypes.size()) {
                argResult = widenThisType(argResult, paramTypes.get(i));
            }
            argResults.add(argResult);
            computation.append(argResult.getComputation());
        }

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirReturnType;

        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirReturnType).append(SPACE)
                .append(invokeOp).append("(")
                .append(receiverCode).append(", \"")
                .append(methodName).append("\"");

        for (var argResult : argResults) {
            computation.append(", ").append(argResult.getCode());
        }

        computation.append(")").append(ollirReturnType).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitNewObject(JmmNode node, Void unused) {
        var className = node.get("name");
        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirType;

        StringBuilder computation = new StringBuilder();

        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirType).append(SPACE)
                .append("new .").append(className).append(END_STMT);

        computation.append("invokespecial(").append(tempVarTyped).append(", \"<init>\" \"").append(className).append("\").V").append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitNewObjectWithArgs(JmmNode node, Void unused) {
        var className = node.get("name");
        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        var argNodes = new ArrayList<JmmNode>();
        for (var child : node.getChildren()) {
            argNodes.add(child);
        }

        var argResults = new ArrayList<OllirExprResult>();
        StringBuilder computation = new StringBuilder();
        for (var argNode : argNodes) {
            var argResult = visit(argNode);
            argResults.add(argResult);
            computation.append(argResult.getComputation());
        }

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirType;

        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirType).append(SPACE)
                .append("new .").append(className).append(END_STMT);

        computation.append("invokespecial(").append(tempVarTyped).append(", \"<init>\" \"").append(className).append("\"");

        for (var argResult : argResults) {
            computation.append(", ").append(argResult.getCode());
        }

        computation.append(").V").append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitNewIntArray(JmmNode node, Void unused) {
        var sizeNode = node.getObject(JmmAttributes.NEW_INT_ARRAY.SIZE, JmmNode.class);
        var sizeExpr = visit(sizeNode);

        JmmType arrayType = types.getExprType(node);
        String ollirArrayType = ollirTypes.toOllirType(arrayType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirArrayType;

        StringBuilder computation = new StringBuilder();
        computation.append(sizeExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirArrayType).append(SPACE)
                .append("new(array, ").append(sizeExpr.getCode()).append(")").append(ollirArrayType).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitNewIntArrayEmpty(JmmNode node, Void unused) {
        JmmType arrayType = types.getExprType(node);
        String ollirArrayType = ollirTypes.toOllirType(arrayType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirArrayType;

        StringBuilder computation = new StringBuilder();
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirArrayType).append(SPACE)
                .append("new(array, 0.i32)").append(ollirArrayType).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitNewIntArrayWithInit(JmmNode node, Void unused) {
        var elements = node.getChildren(EXPR);

        JmmType arrayType = types.getExprType(node);
        String ollirArrayType = ollirTypes.toOllirType(arrayType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirArrayType;

        String sizeCode = elements.size() + ".i32";

        StringBuilder computation = new StringBuilder();

        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirArrayType).append(SPACE)
                .append("new(array, ").append(sizeCode).append(")").append(ollirArrayType).append(END_STMT);

        for (int i = 0; i < elements.size(); i++) {
            var elemExpr = visit(elements.get(i));

            computation.append(elemExpr.getComputation());

            JmmType elementType = types.getExprType(elements.get(i));
            String ollirElementType = ollirTypes.toOllirType(elementType);

            computation.append(tempVar).append("[").append(i).append(".i32").append("]").append(ollirElementType)
                    .append(SPACE).append(ASSIGN).append(ollirElementType).append(SPACE)
                    .append(elemExpr.getCode()).append(END_STMT);
        }

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitArrayAccess(JmmNode node, Void unused) {
        var arrayNode = node.getObject(JmmAttributes.ARRAY_ACCESS.OBJ, JmmNode.class);
        var indexNode = node.getObject(JmmAttributes.ARRAY_ACCESS.INDEX, JmmNode.class);

        var arrayExpr = visit(arrayNode);
        var indexExpr = visit(indexNode);

        JmmType elementType = types.getExprType(node);
        String ollirElementType = ollirTypes.toOllirType(elementType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirElementType;

        String arrayCode = arrayExpr.getCode();
        String arrayNameOnly = arrayCode.substring(0, arrayCode.indexOf('.'));

        StringBuilder computation = new StringBuilder();
        computation.append(arrayExpr.getComputation());
        computation.append(indexExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirElementType).append(SPACE)
                .append(arrayNameOnly).append("[").append(indexExpr.getCode()).append("]").append(ollirElementType).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitArrayLength(JmmNode node, Void unused) {
        var arrayNode = node.getObject(JmmAttributes.ARRAY_LENGTH.OBJ, JmmNode.class);
        var arrayExpr = visit(arrayNode);

        JmmType intType = TypeUtils.intType();
        String ollirIntType = ollirTypes.toOllirType(intType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirIntType;

        String arrayCode = arrayExpr.getCode();

        StringBuilder computation = new StringBuilder();
        computation.append(arrayExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirIntType).append(SPACE)
                .append("arraylength(").append(arrayCode).append(")").append(ollirIntType).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitParenthesis(JmmNode node, Void unused) {
        return visit(node.getChild(0));
    }

    private OllirExprResult visitThisExpr(JmmNode node, Void unused) {
        String className = table.getClassName();
        String code = "this." + className;
        return new OllirExprResult(code, new StringBuilder());
    }

    private OllirExprResult visitUnaryPlus(JmmNode node, Void unused) {
        var inner = visit(node.getChild(0));
        return inner;
    }

    private OllirExprResult visitUnaryMinus(JmmNode node, Void unused) {
        var inner = visit(node.getChild(0));

        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        StringBuilder computation = new StringBuilder();
        computation.append(inner.getComputation());

        String tempVarTyped = ollirTypes.nextTemp() + ollirType;

        computation.append(tempVarTyped).append(SPACE)
                .append(ASSIGN).append(ollirType).append(SPACE)
                .append("0").append(ollirType).append(SPACE)
                .append("-").append(ollirType).append(SPACE)
                .append(inner.getCode()).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult handleIncrementDecrement(JmmNode node, boolean isIncrement) {
        JmmNode target = node.getChild(0);
        while (PARENTHESIS.check(target)) {
            target = target.getChild(0);
        }

        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);
        StringBuilder computation = new StringBuilder();

        if (VAR_REF_EXPR.check(target)) {
            var varName = target.get("name");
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
                String className = table.getClassName();
                String fieldId = ollirTypes.sanitizeId(varName) + ollirType;
                String tempVarTyped = ollirTypes.nextTemp() + ollirType;
                String thisRef = "this." + className;

                // 1. getfield
                computation.append(tempVarTyped).append(SPACE)
                        .append(ASSIGN).append(ollirType).append(SPACE)
                        .append("getfield(").append(thisRef).append(", ").append(fieldId).append(")").append(ollirType).append(END_STMT);

                // 2. increment/decrement
                computation.append(tempVarTyped).append(SPACE)
                        .append(ASSIGN).append(ollirType).append(SPACE)
                        .append(tempVarTyped).append(SPACE)
                        .append(isIncrement ? "+" : "-").append(ollirType).append(SPACE)
                        .append("1").append(ollirType).append(END_STMT);

                // 3. putfield
                computation.append("putfield(").append(thisRef).append(", ").append(fieldId)
                        .append(", ").append(tempVarTyped).append(")").append(ollirType).append(END_STMT);

                return new OllirExprResult(tempVarTyped, computation);
            } else {
                String id = ollirTypes.sanitizeId(varName);
                String varTyped = id + ollirType;

                computation.append(varTyped).append(SPACE)
                        .append(ASSIGN).append(ollirType).append(SPACE)
                        .append(varTyped).append(SPACE)
                        .append(isIncrement ? "+" : "-").append(ollirType).append(SPACE)
                        .append("1").append(ollirType).append(END_STMT);

                return new OllirExprResult(varTyped, computation);
            }
        } else if (FIELD_ACCESS.check(target)) {
            var objExpr = visit(target.getChild(0));
            var fieldName = target.get("name");

            computation.append(objExpr.getComputation());

            String tempVarTyped = ollirTypes.nextTemp() + ollirType;
            String fieldId = ollirTypes.sanitizeId(fieldName) + ollirType;

            // 1. getfield
            computation.append(tempVarTyped).append(SPACE)
                    .append(ASSIGN).append(ollirType).append(SPACE)
                    .append("getfield(").append(objExpr.getCode()).append(", ").append(fieldId).append(")").append(ollirType).append(END_STMT);

            // 2. increment/decrement
            computation.append(tempVarTyped).append(SPACE)
                    .append(ASSIGN).append(ollirType).append(SPACE)
                    .append(tempVarTyped).append(SPACE)
                    .append(isIncrement ? "+" : "-").append(ollirType).append(SPACE)
                    .append("1").append(ollirType).append(END_STMT);

            // 3. putfield
            computation.append("putfield(").append(objExpr.getCode()).append(", ").append(fieldId)
                    .append(", ").append(tempVarTyped).append(")").append(ollirType).append(END_STMT);

            return new OllirExprResult(tempVarTyped, computation);
        } else if (ARRAY_ACCESS.check(target)) {
            var arrayNode = target.getObject(JmmAttributes.ARRAY_ACCESS.OBJ, JmmNode.class);
            var indexNode = target.getObject(JmmAttributes.ARRAY_ACCESS.INDEX, JmmNode.class);

            var arrayExpr = visit(arrayNode);
            var indexExpr = visit(indexNode);

            computation.append(arrayExpr.getComputation());
            computation.append(indexExpr.getComputation());

            String tempVarTyped = ollirTypes.nextTemp() + ollirType;
            String arrayCode = arrayExpr.getCode();
            String arrayNameOnly = arrayCode.substring(0, arrayCode.indexOf('.'));

            // 1. load element
            computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirType).append(SPACE)
                    .append(arrayNameOnly).append("[").append(indexExpr.getCode()).append("]").append(ollirType).append(END_STMT);

            // 2. increment/decrement
            computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirType).append(SPACE)
                    .append(tempVarTyped).append(SPACE)
                    .append(isIncrement ? "+" : "-").append(ollirType).append(SPACE)
                    .append("1").append(ollirType).append(END_STMT);

            // 3. store element
            computation.append(arrayNameOnly).append("[").append(indexExpr.getCode()).append("]").append(ollirType)
                    .append(SPACE).append(ASSIGN).append(ollirType).append(SPACE)
                    .append(tempVarTyped).append(END_STMT);

            return new OllirExprResult(tempVarTyped, computation);
        } else {
            throw new RuntimeException("Unsupported target for increment/decrement: " + target.getKind());
        }
    }

    private OllirExprResult visitPreIncrement(JmmNode node, Void unused) {
        return handleIncrementDecrement(node, true);
    }

    private OllirExprResult visitPreDecrement(JmmNode node, Void unused) {
        return handleIncrementDecrement(node, false);
    }

    private OllirExprResult visitFieldAccess(JmmNode node, Void unused) {
        var objExpr = visit(node.getChild(0));
        var fieldName = node.get("name");

        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        StringBuilder computation = new StringBuilder();
        computation.append(objExpr.getComputation());

        String tempVarTyped = ollirTypes.nextTemp() + ollirType;

        computation.append(tempVarTyped).append(SPACE)
                .append(ASSIGN).append(ollirType).append(SPACE)
                .append("getfield(").append(objExpr.getCode()).append(", ")
                .append(ollirTypes.sanitizeId(fieldName)).append(ollirType)
                .append(")").append(ollirType).append(END_STMT);

        return new OllirExprResult(tempVarTyped, computation);
    }

}
