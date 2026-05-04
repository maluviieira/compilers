package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2026.ast.AccessType;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmAttributes;

import java.util.stream.Collectors;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

/**
 * Generates OLLIR code from JmmNodes that are expressions.
 */
public class OllirExprGeneratorVisitor extends AJmmVisitor<Void, OllirExprResult> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";

    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;


    public OllirExprGeneratorVisitor(SymbolTable table, OptUtils ollirTypes) {
        this.table = table;
        this.types = TypeUtils.with(table);
        this.ollirTypes = ollirTypes; // We need to pass ollirTypes, to ensure labels are unique
    }


    @Override
    protected void buildVisitor() {
        addVisit(VAR_REF_EXPR, this::visitVarRef);
        addVisit(BINARY_EXPR, this::visitBinExpr);
        addVisit(INTEGER_LITERAL, this::visitInteger);
        addVisit(NEW_OBJECT, this::visitNewObject);
        addVisit(NEW_INT_ARRAY, this::visitNewIntArray);
        addVisit(NEW_INT_ARRAY_WITH_INIT, this::visitNewIntArrayWithInit);
        addVisit(ARRAY_ACCESS, this::visitArrayAccess);
        addVisit(ARRAY_LENGTH, this::visitArrayLength);
        addVisit(THIS_EXPR, this::visitThisExpr);
        addVisit(METHOD_CALL_NO_ARGS, this::visitMethodCallNoArgs);
        addVisit(METHOD_CALL_SINGLE_ARG, this::visitMethodCallSingleArg);
    }

    private OllirExprResult visitInteger(JmmNode node, Void unused) {
        var intType = TypeUtils.intType();
        String ollirIntType = ollirTypes.toOllirType(intType);
        String code = node.get("value") + ollirIntType;
        return new OllirExprResult(code);
    }


    private OllirExprResult visitBinExpr(JmmNode node, Void unused) {
        var op = node.get("op");

        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();

        // code to compute the children
        computation.append(lhs.getComputation());
        computation.append(rhs.getComputation());

        // code to compute self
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

    private OllirExprResult visitVarRef(JmmNode node, Void unused) {

        var id = ollirTypes.sanitizeId(node.get("name"));
        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);


        String code = id + ollirType;

        return new OllirExprResult(code);

    }

    private OllirExprResult visitNewObject(JmmNode node, Void unused) {
        var className = node.get(JmmAttributes.NEW_OBJECT.NAME);
        JmmType type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);
        
        String code = "new ." + className + ollirType;
        
        return new OllirExprResult(code);
    }

    private OllirExprResult visitNewIntArray(JmmNode node, Void unused) {
        // Get the size expression
        var sizeNode = node.getObject(JmmAttributes.NEW_INT_ARRAY.SIZE, JmmNode.class);
        var sizeExpr = visit(sizeNode);
        
        // Get the array type
        JmmType arrayType = types.getExprType(node);
        String ollirArrayType = ollirTypes.toOllirType(arrayType);
        
        // Create temp variable for result
        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirArrayType;
        
        // Build computation: size calculation + new array allocation
        // OLLIR syntax: new(array, size).arraytype
        StringBuilder computation = new StringBuilder();
        computation.append(sizeExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirArrayType).append(SPACE)
                .append("new(array, ").append(sizeExpr.getCode()).append(")").append(ollirArrayType).append(END_STMT);
        
        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitNewIntArrayWithInit(JmmNode node, Void unused) {
        // Get the elements list
        var elements = node.getChildren(EXPR);
        
        // array type
        JmmType arrayType = types.getExprType(node);
        String ollirArrayType = ollirTypes.toOllirType(arrayType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirArrayType;
        
        // Create size expression (number of elements as integer literal)
        String sizeCode = elements.size() + ".i32";
        
        // Build computation: array allocation + element assignments
        StringBuilder computation = new StringBuilder();
        
        // 1. Allocate array with size = number of elements
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirArrayType).append(SPACE)
                .append("new(array, ").append(sizeCode).append(")").append(ollirArrayType).append(END_STMT);
        
        // 2. Store each element into the array
        for (int i = 0; i < elements.size(); i++) {
            var elemExpr = visit(elements.get(i));
            
            // Add element computation
            computation.append(elemExpr.getComputation());
            
            // tempVar[i].elementType :=.elementType elemValue;
            JmmType elementType = types.getExprType(elements.get(i));
            String ollirElementType = ollirTypes.toOllirType(elementType);

            computation.append(tempVar).append("[").append(i).append(".i32").append("]").append(ollirElementType)
                    .append(SPACE).append(ASSIGN).append(ollirElementType).append(SPACE)
                    .append(elemExpr.getCode()).append(END_STMT);
        }
        
        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitArrayAccess(JmmNode node, Void unused) {
        // Get array and index expressions
        var arrayNode = node.getObject(JmmAttributes.ARRAY_ACCESS.OBJ, JmmNode.class);
        var indexNode = node.getObject(JmmAttributes.ARRAY_ACCESS.INDEX, JmmNode.class);
        
        var arrayExpr = visit(arrayNode);
        var indexExpr = visit(indexNode);
        
        // Get element type
        JmmType elementType = types.getExprType(node);
        String ollirElementType = ollirTypes.toOllirType(elementType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirElementType;
        
        // For array access, we need just the variable name without type
        String arrayCode = arrayExpr.getCode();
        String arrayNameOnly = arrayCode.substring(0, arrayCode.indexOf('.'));
        
        // Build computation: index calculation + array read
        // OLLIR: tmp.type :=.type arrayName[index].elementType;
        StringBuilder computation = new StringBuilder();
        computation.append(arrayExpr.getComputation());
        computation.append(indexExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirElementType).append(SPACE)
                .append(arrayNameOnly).append("[").append(indexExpr.getCode()).append("]").append(ollirElementType).append(END_STMT);
        
        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitArrayLength(JmmNode node, Void unused) {
        // Get the array expression
        var arrayNode = node.getObject(JmmAttributes.ARRAY_LENGTH.OBJ, JmmNode.class);
        var arrayExpr = visit(arrayNode);

        JmmType intType = TypeUtils.intType();
        String ollirIntType = ollirTypes.toOllirType(intType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirIntType;
        
        // Get the array with its type
        String arrayCode = arrayExpr.getCode();
        
        // Build computation
        StringBuilder computation = new StringBuilder();
        computation.append(arrayExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirIntType).append(SPACE)
                .append("arraylength(").append(arrayCode).append(")").append(ollirIntType).append(END_STMT);
        
        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitThisExpr(JmmNode node, Void unused) {
        // 'this' reference - return typed code "this.ClassName"
        String className = table.getClassName();
        String code = "this." + className;
        return new OllirExprResult(code, new StringBuilder());
    }

    private OllirExprResult visitMethodCallNoArgs(JmmNode node, Void unused) {
        // Get the object expression
        var objNode = node.getObject(JmmAttributes.METHOD_CALL_NO_ARGS.OBJ, JmmNode.class);
        var methodName = ollirTypes.sanitizeId(node.get(JmmAttributes.METHOD_CALL_NO_ARGS.NAME));
        
        var objExpr = visit(objNode);
        
        // Get return type
        JmmType returnType = types.getExprType(node);
        String ollirReturnType = ollirTypes.toOllirType(returnType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirReturnType;
        
        // Build computation: invokevirtual(obj, "methodName").returnType;
        StringBuilder computation = new StringBuilder();
        computation.append(objExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirReturnType).append(SPACE)
                .append("invokevirtual(").append(objExpr.getCode()).append(", \"").append(methodName).append("\")").append(ollirReturnType).append(END_STMT);
        
        return new OllirExprResult(tempVarTyped, computation);
    }

    private OllirExprResult visitMethodCallSingleArg(JmmNode node, Void unused) {
        // Get the object and argument expressions
        var objNode = node.getObject(JmmAttributes.METHOD_CALL_SINGLE_ARG.OBJ, JmmNode.class);
        var argNode = node.getObject(JmmAttributes.METHOD_CALL_SINGLE_ARG.SINGLE_ARG, JmmNode.class);
        var methodName = ollirTypes.sanitizeId(node.get(JmmAttributes.METHOD_CALL_SINGLE_ARG.NAME));
        
        var objExpr = visit(objNode);
        var argExpr = visit(argNode);

        JmmType returnType = types.getExprType(node);
        String ollirReturnType = ollirTypes.toOllirType(returnType);

        String tempVar = ollirTypes.nextTemp();
        String tempVarTyped = tempVar + ollirReturnType;
        
        // Build computation: invokevirtual(obj, "methodName", arg).returnType;
        StringBuilder computation = new StringBuilder();
        computation.append(objExpr.getComputation());
        computation.append(argExpr.getComputation());
        computation.append(tempVarTyped).append(SPACE).append(ASSIGN).append(ollirReturnType).append(SPACE)
                .append("invokevirtual(").append(objExpr.getCode()).append(", \"").append(methodName).append("\", ").append(argExpr.getCode()).append(")").append(ollirReturnType).append(END_STMT);
        
        return new OllirExprResult(tempVarTyped, computation);
    }

}

