package pt.up.fe.comp2026.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import org.specs.comp.ollir.type.ArrayType;
import org.specs.comp.ollir.type.BuiltinKind;
import org.specs.comp.ollir.type.BuiltinType;
import org.specs.comp.ollir.type.ClassType;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp2026.optimization.OptUtils;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.classmap.FunctionClassMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;
import pt.up.fe.specs.util.utilities.StringLines;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Generates Jasmin code from an OllirResult.
 * <p>
 * One JasminGenerator instance per OllirResult.
 */
public class JasminGenerator {

    private static final String NL = "\n";
    private static final String TAB = "   ";
    private static final java.util.Set<String> JASMIN_KEYWORDS = java.util.Set.of(
            "field", "method", "class", "interface", "extends", "super",
            "public", "private", "protected", "static", "final", "synchronized",
            "volatile", "transient", "native", "abstract", "strictfp"
    );

    private final OllirResult ollirResult;

    private List<Report> reports;

    private String code;

    private Method currentMethod;

    boolean isInsideAssignment;

    private final JasminUtils types;
    private OptUtils utils;
    private final FunctionClassMap<TreeNode, String> generators;

    public JasminGenerator(OllirResult ollirResult) {
        this.ollirResult = ollirResult;

        reports = new ArrayList<>();
        code = null;
        currentMethod = null;
        isInsideAssignment = false;

        types = new JasminUtils(ollirResult);
        utils = null;
        this.generators = new FunctionClassMap<>();
        generators.put(ClassUnit.class, this::generateClassUnit);
        generators.put(Method.class, this::generateMethod);
        generators.put(AssignInstruction.class, this::generateAssign);
        generators.put(SingleOpInstruction.class, this::generateSingleOp);
        generators.put(LiteralElement.class, this::generateLiteral);
        generators.put(Operand.class, this::generateOperand);
        generators.put(ArrayOperand.class, this::generateArrayOperand);
        generators.put(BinaryOpInstruction.class, this::generateBinaryOp);
        generators.put(ReturnInstruction.class, this::generateReturn);
        generators.put(InvokeStaticInstruction.class, this::generateInvokeStatic);
        generators.put(InvokeVirtualInstruction.class, this::generateInvokeVirtual);
        generators.put(InvokeSpecialInstruction.class, this::generateInvokeSpecial);
        generators.put(NewInstruction.class, this::generateNew);
        generators.put(ArrayLengthInstruction.class, this::generateArrayLength);
        generators.put(GotoInstruction.class, this::generateGoto);
        generators.put(OpCondInstruction.class, this::generateOpCond);
        generators.put(SingleOpCondInstruction.class, this::generateSingleOpCond);
        generators.put(PutFieldInstruction.class, this::generatePutField);
        generators.put(GetFieldInstruction.class, this::generateGetField);
        generators.put(LdcInstruction.class, this::generateLdc);
    }


    private String apply(TreeNode node) {
        var code = new StringBuilder();
        code.append(generators.apply(node));
        return code.toString();
    }

    public List<Report> getReports() {
        return reports;
    }

    public String build() {
        if (code == null) {
            code = apply(ollirResult.getOllirClass());
        }
        return code;
    }

    private String generateClassUnit(ClassUnit classUnit) {
        var code = new StringBuilder();

        var nameWithPackage = ollirResult.getOllirClass().getClassFullyQualifiedName().replace('.', '/');
        code.append(".class public ").append(nameWithPackage).append(NL).append(NL);

        var superClass = ollirResult.getOllirClass().getSuperClass();
        var fullSuperClass = superClass != null && !superClass.isEmpty()
                ? types.resolveClassname(superClass)
                : "java/lang/Object";

        code.append(".super ").append(fullSuperClass).append(NL);

        for (var field : classUnit.getFields()) {
            var fieldAccess = "public ";
            var fieldDesc = types.getTypeDescriptor(field.getFieldType());
            var fieldName = quoteIfKeyword(field.getFieldName());
            code.append(".field ").append(fieldAccess)
                    .append(fieldName).append(" ")
                    .append(fieldDesc).append(NL);
        }

        var defaultConstructor = """
                ;default constructor
                .method public <init>()V
                    aload_0
                    invokespecial %s/<init>()V
                    return
                .end method
                """.formatted(fullSuperClass);
        code.append(defaultConstructor);

        for (var method : ollirResult.getOllirClass().getMethods()) {
            if (method.isConstructMethod()) {
                continue;
            }
            code.append(apply(method));
        }

        return code.toString();
    }

    private String generateMethod(Method method) {
        currentMethod = method;
        utils = new OptUtils(null);

        var code = new StringBuilder();

        var modifier = types.getModifier(AccessModifier.PUBLIC);
        var staticMod = method.isStaticMethod() ? "static " : "";
        var methodName = method.getMethodName();

        var params = method.getParams().stream()
                .map(p -> types.getTypeDescriptor(p.getType()))
                .collect(Collectors.joining());

        var returnType = types.getTypeDescriptor(method.getReturnType());

        code.append("\n.method ").append(modifier)
                .append(staticMod)
                .append(methodName)
                .append("(" + params + ")" + returnType).append(NL);

        var bodyCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            var labels = method.getLabels(inst);
            for (var label : labels) {
                bodyCode.append(TAB).append(label).append(":").append(NL);
            }
            var instCode = StringLines.getLines(apply(inst)).stream()
                    .collect(Collectors.joining(NL + TAB, TAB, NL));
            bodyCode.append(instCode);
        }

        int maxReg = method.getVarTable().values().stream()
                .mapToInt(Descriptor::getVirtualReg)
                .max()
                .orElse(0);
        code.append(TAB).append(".limit stack 99").append(NL);
        code.append(TAB).append(".limit locals ").append(maxReg + 1).append(NL);

        code.append(TAB).append(bodyCode);

        code.append(".end method\n");

        currentMethod = null;
        return code.toString();
    }

    private String generateAssign(AssignInstruction assign) {
        try {
            isInsideAssignment = true;

            var code = new StringBuilder();
            var lhs = assign.getDest();

            if (lhs instanceof ArrayOperand arrayDest) {
                code.append(handleArrayStore(arrayDest, assign.getRhs()));
            } else {
                code.append(apply(assign.getRhs()));

                var operand = (Operand) lhs;
                var isVoid = operand.getType() instanceof BuiltinType bt
                        && bt.getKind() == BuiltinKind.VOID;
                if (!isVoid) {
                    var reg = currentMethod.getVarTable().get(operand.getName());
                    code.append(types.getStore(reg)).append(NL);
                }
            }

            return code.toString();
        } finally {
            isInsideAssignment = false;
        }
    }

    private String handleArrayStore(ArrayOperand arrayDest, Instruction rhs) {
        var code = new StringBuilder();

        var arrayReg = currentMethod.getVarTable().get(arrayDest.getName());
        code.append(types.getLoad(arrayReg)).append(NL);

        for (var index : arrayDest.getIndexOperands()) {
            code.append(apply(index));
        }

        code.append(apply(rhs));

        var elementType = arrayDest.getType();
        if (elementType instanceof ArrayType) {
            var inner = ((ArrayType) elementType).getElementType();
            if (inner instanceof BuiltinType bt && bt.getKind() == BuiltinKind.INT32) {
                code.append("iastore").append(NL);
            } else {
                code.append("aastore").append(NL);
            }
        } else if (elementType instanceof BuiltinType bt) {
            code.append(switch (bt.getKind()) {
                case INT32, BOOLEAN -> "iastore";
                default -> "aastore";
            }).append(NL);
        } else {
            code.append("aastore").append(NL);
        }

        return code.toString();
    }

    private String generateSingleOp(SingleOpInstruction singleOp) {
        var element = singleOp.getSingleOperand();
        if (element instanceof ArrayOperand arrayOp) {
            return handleArrayLoad(arrayOp);
        }
        return apply(element);
    }

    private String handleArrayLoad(ArrayOperand arrayOp) {
        var code = new StringBuilder();
        var arrayReg = currentMethod.getVarTable().get(arrayOp.getName());
        code.append(types.getLoad(arrayReg)).append(NL);
        for (var index : arrayOp.getIndexOperands()) {
            code.append(apply(index));
        }
        var elementType = arrayOp.getType();
        if (elementType instanceof ArrayType) {
            var inner = ((ArrayType) elementType).getElementType();
            if (inner instanceof BuiltinType bt && bt.getKind() == BuiltinKind.INT32) {
                code.append("iaload").append(NL);
            } else {
                code.append("aaload").append(NL);
            }
        } else if (elementType instanceof BuiltinType bt) {
            code.append(switch (bt.getKind()) {
                case INT32, BOOLEAN -> "iaload";
                default -> "aaload";
            }).append(NL);
        } else {
            code.append("aaload").append(NL);
        }
        return code.toString();
    }

    private String generateLiteral(LiteralElement literal) {
        var raw = literal.getLiteral();
        var type = literal.getType();
        if (type instanceof BuiltinType bt) {
            if (bt.getKind() == BuiltinKind.BOOLEAN) {
                if ("true".equals(raw) || "1".equals(raw)) {
                    return "iconst_1" + NL;
                } else {
                    return "iconst_0" + NL;
                }
            }
        }
        if (raw.startsWith("\"") && raw.endsWith("\"")) {
            return "ldc " + raw + NL;
        }
        return "ldc " + raw + NL;
    }

    private String generateOperand(Operand operand) {
        var name = operand.getName();
        var type = operand.getType();

        // OLLIR represents boolean literals as Operand(name="true"/"false", type=BOOLEAN)
        if (type instanceof BuiltinType bt && bt.getKind() == BuiltinKind.BOOLEAN) {
            if ("true".equals(name)) {
                return "iconst_1" + NL;
            }
            if ("false".equals(name)) {
                return "iconst_0" + NL;
            }
        }

        var reg = currentMethod.getVarTable().get(name);
        if (reg == null) {
            if ("this".equals(name) || "self".equals(name)) {
                return "aload_0" + NL;
            }
            return "aload 0" + NL;
        }
        return types.getLoad(reg) + NL;
    }

    private String generateArrayOperand(ArrayOperand arrayOp) {
        return handleArrayLoad(arrayOp);
    }

    private int cmpLabelCounter = 0;

    private String generateBinaryOp(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();

        var opType = binaryOp.getOperation().getOpType();
        var isComparison = opType.isConditional();

        if (isComparison) {
            code.append(apply(binaryOp.getLeftOperand()));
            code.append(apply(binaryOp.getRightOperand()));

            var labelTrue = "_cmpTrue" + (cmpLabelCounter++);
            var labelEnd = "_cmpEnd" + (cmpLabelCounter++);

            var jasmOp = switch (opType) {
                case EQ -> "if_icmpeq";
                case NEQ -> "if_icmpne";
                case LTH -> "if_icmplt";
                case GTH -> "if_icmpgt";
                case LTE -> "if_icmple";
                case GTE -> "if_icmpge";
                default -> throw new NotImplementedException(opType);
            };

            code.append(jasmOp).append(" ").append(labelTrue).append(NL);
            code.append("iconst_0").append(NL);
            code.append("goto ").append(labelEnd).append(NL);
            code.append(labelTrue).append(":").append(NL);
            code.append("iconst_1").append(NL);
            code.append(labelEnd).append(":").append(NL);
        } else {
            code.append(apply(binaryOp.getLeftOperand()));
            code.append(apply(binaryOp.getRightOperand()));

            var typePrefix = types.getTypePrefix(binaryOp.getOperation().getTypeInfo());

            var op = switch (opType) {
                case ADD -> "add";
                case SUB -> "sub";
                case MUL -> "mul";
                case DIV -> "div";
                case REM -> "rem";
                case LOGICAL_AND, BITWISE_AND -> "and";
                case LOGICAL_OR, BITWISE_OR -> "or";
                default -> throw new NotImplementedException(opType);
            };

            code.append(typePrefix).append(op).append(NL);
        }

        return code.toString();
    }

    private String generateReturn(ReturnInstruction returnInst) {
        var code = new StringBuilder();

        var returnType = returnInst.getReturnType();
        var typePrefix = types.getTypePrefix(returnType);

        returnInst.getOperand().ifPresent(op -> code.append(apply(op)));

        code.append(typePrefix).append("return").append(NL);
        return code.toString();
    }

    private String generateInvokeStatic(InvokeStaticInstruction call) {
        var code = new StringBuilder();

        var caller = call.getCaller();
        String className;
        if (caller instanceof LiteralElement lit) {
            className = types.resolveClassname(lit.getLiteral());
        } else {
            className = types.resolveClassname(((Operand) caller).getName());
        }

        var methodName = call.getMethodName();
        String methodNameStr;
        if (methodName instanceof LiteralElement lit) {
            methodNameStr = lit.getLiteral();
        } else {
            methodNameStr = methodName.toString();
        }

        for (var arg : call.getArguments()) {
            code.append(apply(arg));
        }

        var paramDescriptors = call.getArguments().stream()
                .map(arg -> types.getTypeDescriptor(arg.getType()))
                .collect(Collectors.joining());

        var returnDesc = types.getTypeDescriptor(call.getReturnType());

        code.append("invokestatic ")
                .append(className).append("/").append(methodNameStr)
                .append("(").append(paramDescriptors).append(")").append(returnDesc).append(NL);

        return code.toString();
    }

    private String generateInvokeVirtual(InvokeVirtualInstruction call) {
        var code = new StringBuilder();

        code.append(apply(call.getCaller()));

        var methodName = call.getMethodName();
        String methodNameStr;
        if (methodName instanceof LiteralElement lit) {
            methodNameStr = lit.getLiteral();
        } else {
            methodNameStr = methodName.toString();
        }

        for (var arg : call.getArguments()) {
            code.append(apply(arg));
        }

        var paramDescriptors = resolveMethodParams(call.getCaller(), methodNameStr, call.getArguments());
        var returnDesc = types.getTypeDescriptor(call.getReturnType());

        var callerType = call.getCaller().getType();
        var classDesc = types.getTypeDescriptor(callerType);
        var className = classDesc.substring(1, classDesc.length() - 1);

        code.append("invokevirtual ")
                .append(className).append("/").append(methodNameStr)
                .append("(").append(paramDescriptors).append(")").append(returnDesc).append(NL);

        return code.toString();
    }

    private String resolveMethodParams(Element caller, String methodName, List<Element> args) {
        // Try to resolve the actual method parameter types from the target class
        var callerType = caller.getType();
        if (callerType instanceof ClassType ct) {
            var className = ct.getName();
            try {
                var resolved = types.resolveClassname(className);
                var javaName = resolved.replace('/', '.');
                var targetClass = Class.forName(javaName);
                for (var method : targetClass.getMethods()) {
                    if (method.getName().equals(methodName) && method.getParameterCount() == args.size()) {
                        var paramTypes = method.getParameterTypes();
                        return java.util.Arrays.stream(paramTypes)
                                .map(t -> {
                                    if (t == int.class) return "I";
                                    if (t == boolean.class) return "Z";
                                    if (t == void.class) return "V";
                                    if (t == long.class) return "J";
                                    if (t == float.class) return "F";
                                    if (t == double.class) return "D";
                                    return "L" + t.getName().replace('.', '/') + ";";
                                })
                                .collect(Collectors.joining());
                    }
                }
            } catch (ClassNotFoundException e) {
                // Fall through to use argument types
            }
        }
        // Fallback: use argument types
        return args.stream()
                .map(arg -> types.getTypeDescriptor(arg.getType()))
                .collect(Collectors.joining());
    }

    private String generateInvokeSpecial(InvokeSpecialInstruction call) {
        var code = new StringBuilder();

        code.append(apply(call.getCaller()));

        var methodName = call.getMethodName();
        String methodNameStr;
        if (methodName instanceof LiteralElement lit) {
            methodNameStr = lit.getLiteral();
        } else {
            methodNameStr = methodName.toString();
        }

        for (var arg : call.getArguments()) {
            code.append(apply(arg));
        }

        var superClassOpt = call.getSuperClass();
        String className;
        if (superClassOpt.isPresent()) {
            className = types.resolveClassname(superClassOpt.get());
        } else {
            var callerType = call.getCaller().getType();
            var classDesc = types.getTypeDescriptor(callerType);
            className = classDesc.substring(1, classDesc.length() - 1);
        }

        var paramDescriptors = call.getArguments().stream()
                .map(arg -> types.getTypeDescriptor(arg.getType()))
                .collect(Collectors.joining());

        var returnDesc = types.getTypeDescriptor(call.getReturnType());

        code.append("invokespecial ")
                .append(className).append("/").append(methodNameStr)
                .append("(").append(paramDescriptors).append(")").append(returnDesc).append(NL);

        return code.toString();
    }

    private String generateNew(NewInstruction newInst) {
        var code = new StringBuilder();

        var caller = newInst.getCaller();
        String className;
        if (caller instanceof LiteralElement lit) {
            className = types.resolveClassname(lit.getLiteral());
        } else {
            className = types.resolveClassname(((Operand) caller).getName());
        }

        code.append("new ").append(className).append(NL);
        code.append("dup").append(NL);

        return code.toString();
    }

    private String generateArrayLength(ArrayLengthInstruction arrayLen) {
        var code = new StringBuilder();
        code.append(apply(arrayLen.getCaller()));
        code.append("arraylength").append(NL);
        return code.toString();
    }

    private String generateGoto(GotoInstruction gotoInst) {
        return "goto " + gotoInst.getLabel() + NL;
    }

    private String generateOpCond(OpCondInstruction condBranch) {
        var code = new StringBuilder();

        var condInst = (BinaryOpInstruction) condBranch.getCondition();

        code.append(apply(condInst.getLeftOperand()));
        code.append(apply(condInst.getRightOperand()));

        var opType = condInst.getOperation().getOpType();
        var label = condBranch.getLabel();

        var jasmOp = switch (opType) {
            case EQ -> "if_icmpeq";
            case NEQ -> "if_icmpne";
            case LTH -> "if_icmplt";
            case GTH -> "if_icmpgt";
            case LTE -> "if_icmple";
            case GTE -> "if_icmpge";
            default -> throw new NotImplementedException("Branch condition: " + opType);
        };

        code.append(jasmOp).append(" ").append(label).append(NL);

        return code.toString();
    }

    private String generateSingleOpCond(SingleOpCondInstruction condBranch) {
        var code = new StringBuilder();

        var condInst = (SingleOpInstruction) condBranch.getCondition();
        code.append(apply(condInst));

        var label = condBranch.getLabel();
        code.append("ifne ").append(label).append(NL);

        return code.toString();
    }

    private String generatePutField(PutFieldInstruction putField) {
        var code = new StringBuilder();

        code.append(apply(putField.getObject()));
        code.append(apply(putField.getValue()));

        var fieldName = putField.getField().getName();
        var fieldType = types.getTypeDescriptor(putField.getField().getType());

        var objType = types.getTypeDescriptor(putField.getObject().getType());
        var className = objType.substring(1, objType.length() - 1);
        var objClassName = className.replace('.', '/');

        code.append("putfield ").append(objClassName).append("/").append(fieldName)
                .append(" ").append(fieldType).append(NL);

        return code.toString();
    }

    private String generateGetField(GetFieldInstruction getField) {
        var code = new StringBuilder();

        code.append(apply(getField.getObject()));

        var fieldName = getField.getField().getName();
        var fieldType = types.getTypeDescriptor(getField.getField().getType());

        var objType = types.getTypeDescriptor(getField.getObject().getType());
        var className = objType.substring(1, objType.length() - 1);

        code.append("getfield ").append(className).append("/").append(fieldName)
                .append(" ").append(fieldType).append(NL);

        return code.toString();
    }

    private String generateLdc(LdcInstruction ldc) {
        return "ldc " + ldc.getElement().getLiteral() + NL;
    }

    private String quoteIfKeyword(String name) {
        return JASMIN_KEYWORDS.contains(name) ? "'" + name + "'" : name;
    }

}