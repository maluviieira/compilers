package pt.up.fe.comp2026.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import org.specs.comp.ollir.type.*;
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
import java.util.Objects;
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
        generators.put(TreeNode.class, node -> "");
        generators.put(ClassUnit.class, this::generateClassUnit);
        generators.put(Method.class, this::generateMethod);
        generators.put(AssignInstruction.class, this::generateAssign);
        generators.put(SingleOpInstruction.class, this::generateSingleOp);
        generators.put(LiteralElement.class, this::generateLiteral);
        generators.put(Operand.class, this::generateOperand);
        generators.put(BinaryOpInstruction.class, this::generateBinaryOp);
        generators.put(ReturnInstruction.class, this::generateReturn);
        generators.put(NewInstruction.class, this::generateNew);
        generators.put(CallInstruction.class, this::generateCall);
        generators.put(GetFieldInstruction.class, this::generateGetField);
        generators.put(PutFieldInstruction.class, this::generatePutField);
        generators.put(ArrayOperand.class, this::generateArrayOperand);
        generators.put(GotoInstruction.class, this::generateGoto);
        generators.put(SingleOpCondInstruction.class, this::generateSingleOpCond);
        generators.put(OpCondInstruction.class, this::generateOpCond);
        generators.put(ArrayLengthInstruction.class, this::generateArrayLength);
        generators.put(UnaryOpInstruction.class, this::generateUnaryOp);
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
        code.append(".class public ").append(nameWithPackage).append(NL);

        // TODO: When you support 'extends', this must be updated
        var superClassName = ollirResult.getOllirClass().getSuperClass();
        var fullSuperClass = types.getFullClassName(superClassName);

        code.append(".super ").append(fullSuperClass).append(NL);

        for (var field : classUnit.getFields()) {
            var fieldName = field.getFieldName();
            var fieldTypeObj = field.getFieldType();
            var fieldType = types.getTypeDescriptor(fieldTypeObj);
            var fieldLine = ".field public '" + fieldName + "' " + fieldType;
            code.append(fieldLine).append(NL);
        }

        Method constructorMethod = null;
        for (var method : ollirResult.getOllirClass().getMethods()) {
            if (method.isConstructMethod()) {
                constructorMethod = method;
                break;
            }
        }

        if (constructorMethod != null && constructorMethod.getInstructions() != null && !constructorMethod.getInstructions().isEmpty()) {
            code.append(apply(constructorMethod));
        } else {
            var defaultConstructor = """
                    ;default constructor
                    .method public <init>()V
                        .limit stack 1
                        .limit locals 1
                        aload_0
                        invokespecial %s/<init>()V
                        return
                    .end method
                    """.formatted(fullSuperClass);
            code.append(defaultConstructor);
        }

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

        var modifier = method.isConstructMethod() ? "public " : types.getModifier(method.getMethodAccessModifier());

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
            if (labels != null && !labels.isEmpty()) {
                for (var label : labels) {
                    bodyCode.append(label).append(":").append(NL);
                }
            }

            var instCode = apply(inst);
            if (inst instanceof CallInstruction call && !(call.getReturnType() instanceof BuiltinType builtin && builtin.getKind() == BuiltinKind.VOID)) {
                instCode += "pop" + NL;
            }
            var lines = StringLines.getLines(instCode);
            if (!lines.isEmpty()) {
                var formatted = lines.stream()
                        .collect(Collectors.joining(NL + TAB, TAB, NL));
                bodyCode.append(formatted);
            }
        }

        int maxReg = method.getVarTable().values().stream()
                .mapToInt(Descriptor::getVirtualReg)
                .max()
                .orElse(0);
        
        // Calculate stack limit - estimate based on instructions
        int stackLimit = calculateStackLimit(method);
        
        // Add limits
        code.append(TAB).append(".limit stack ").append(stackLimit).append(NL);
        code.append(TAB).append(".limit locals ").append(maxReg + 1).append(NL);

        code.append(TAB).append(bodyCode);

        if (returnType.equals("V")) {
            var instructions = method.getInstructions();
            if (instructions == null || instructions.isEmpty() || !(instructions.getLast() instanceof ReturnInstruction)) {
                code.append(TAB).append("return").append(NL);
            }
        }

        code.append(".end method\n");
        currentMethod = null;
        return code.toString();
    }

    private String generateAssign(AssignInstruction assign) {
        try {
            isInsideAssignment = true;
            var code = new StringBuilder();
            var lhs = assign.getDest();

            if (lhs instanceof ArrayOperand arrayOp) {
                // 1. Load the array reference
                var reg = currentMethod.getVarTable().get(arrayOp.getName());
                code.append(types.getLoad(reg)).append(NL);

                // 2. Load the index
                var index = arrayOp.getIndexOperands().getFirst();
                code.append(apply(index));

                // 3. Load/evaluate the RHS value
                code.append(apply(assign.getRhs()));

                // 4. Store value in array
                var type = arrayOp.getType();
                var arrayStore = types.getTypePrefix(type) + "astore";
                code.append(arrayStore).append(NL);
            } else {
                var operand = (Operand) lhs;
                var reg = currentMethod.getVarTable().get(operand.getName());

                // Optimization: iinc
                if (assign.getRhs() instanceof BinaryOpInstruction binOp) {
                    var opType = binOp.getOperation().getOpType();
                    if (opType == OperationType.ADD || opType == OperationType.SUB) {
                        Element left = binOp.getLeftOperand();
                        Element right = binOp.getRightOperand();
                        
                        Operand op = null;
                        LiteralElement lit = null;
                        
                        if (left instanceof Operand && ((Operand) left).getName().equals(operand.getName()) && right instanceof LiteralElement) {
                            op = (Operand) left;
                            lit = (LiteralElement) right;
                        } else if (opType == OperationType.ADD && right instanceof Operand && ((Operand) right).getName().equals(operand.getName()) && left instanceof LiteralElement) {
                            op = (Operand) right;
                            lit = (LiteralElement) left;
                        }
                        
                        if (op != null && lit != null) {
                            try {
                                int constVal = Integer.parseInt(lit.getLiteral());
                                if (opType == OperationType.SUB) {
                                    constVal = -constVal;
                                }
                                if (constVal >= -128 && constVal <= 127) {
                                    return "iinc " + reg.getVirtualReg() + " " + constVal + NL;
                                }
                            } catch (NumberFormatException e) {
                                // Fall back to normal assignment
                            }
                        }
                    }
                }

                // Assume Operand (normal local variable store)
                // generate code for loading what's on the right
                code.append(apply(assign.getRhs()));
                var isVoid = operand.getType() instanceof BuiltinType bt
                        && bt.getKind() == BuiltinKind.VOID;
                if (!isVoid) {
                    code.append(types.getStore(reg)).append(NL);
                }
            }

            return code.toString();
        } finally {
            isInsideAssignment = false;
        }
    }

    private String generateSingleOp(SingleOpInstruction singleOp) {
        return apply(singleOp.getSingleOperand());
    }

    private String generateLiteral(LiteralElement literal) {
        var valueStr = literal.getLiteral();
        if (literal.getType() instanceof BuiltinType bt && bt.getKind() == BuiltinKind.BOOLEAN) {
            return valueStr.equals("0") || valueStr.equals("false") ? "iconst_0" + NL : "iconst_1" + NL;
        }
        try {
            int value = Integer.parseInt(valueStr);
            if (value == -1) {
                return "iconst_m1" + NL;
            } else if (value >= 0 && value <= 5) {
                return "iconst_" + value + NL;
            } else if (value >= -128 && value <= 127) {
                return "bipush " + value + NL;
            } else if (value >= -32768 && value <= 32767) {
                return "sipush " + value + NL;
            }
        } catch (NumberFormatException e) {
            // Fall back to ldc for non-integers
        }
        return "ldc " + valueStr + NL;
    }

    private String generateOperand(Operand operand) {
        if (operand instanceof ArrayOperand arrayOp) {
            return generateArrayOperand(arrayOp);
        }
        if (operand.getType() instanceof BuiltinType bt && bt.getKind() == BuiltinKind.BOOLEAN) {
            var name = operand.getName();
            if (name.equals("true")) return "iconst_1" + NL;
            if (name.equals("false")) return "iconst_0" + NL;
        }
        // get register
        var reg = currentMethod.getVarTable().get(operand.getName());
        if (reg == null) {
            return "aload 0" + NL;
        }

        return types.getLoad(reg) + NL;
    }


    private String generateBinaryOp(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();
        var opType = binaryOp.getOperation().getOpType();
        var left = binaryOp.getLeftOperand();
        var right = binaryOp.getRightOperand();

        if (opType == OperationType.LTH || opType == OperationType.LTE ||
            opType == OperationType.GTH || opType == OperationType.GTE ||
            opType == OperationType.EQ || opType == OperationType.NEQ) {
            if (left instanceof LiteralElement lit && isZero(lit)) {
                code.append(apply(right));
                code.append(generateComparison(zeroBranchInstFlipped(opType)));
                return code.toString();
            } else if (right instanceof LiteralElement lit && isZero(lit)) {
                code.append(apply(left));
                code.append(generateComparison(zeroBranchInst(opType)));
                return code.toString();
            }
        }

        // load values on the left and on the right
        code.append(apply(left));
        code.append(apply(right));

        var typePrefix = types.getTypePrefix(binaryOp.getOperation().getTypeInfo());

        // apply operation
        switch (opType) {
            case ADD -> code.append(typePrefix).append("add").append(NL);
            case SUB -> code.append(typePrefix).append("sub").append(NL);
            case MUL -> code.append(typePrefix).append("mul").append(NL);
            case DIV -> code.append(typePrefix).append("div").append(NL);
            case REM -> code.append(typePrefix).append("rem").append(NL);
            case LTH -> code.append(generateComparison("if_icmplt"));
            case LTE -> code.append(generateComparison("if_icmple"));
            case GTH -> code.append(generateComparison("if_icmpgt"));
            case GTE -> code.append(generateComparison("if_icmpge"));
            case EQ -> code.append(generateComparison("if_icmpeq"));
            case NEQ -> code.append(generateComparison("if_icmpne"));
            case LOGICAL_AND -> code.append("iand").append(NL);
            case LOGICAL_OR -> code.append("ior").append(NL);
            default -> throw new NotImplementedException(opType);
        }

        return code.toString();
    }

    private String generateReturn(ReturnInstruction returnInst) {
        var code = new StringBuilder();

        var returnType = returnInst.getReturnType();

        // Load operand into the stack, if present
        returnInst.getOperand().ifPresent(op -> code.append(apply(op)));

        // Handle void returns specially
        if (returnType instanceof BuiltinType builtinType && builtinType.getKind() == BuiltinKind.VOID) {
            code.append("return").append(NL);
        } else {
            var typePrefix = types.getTypePrefix(returnType);
            code.append(typePrefix).append("return").append(NL);
        }

        return code.toString();
    }

     // Calculate stack limit for a method by simulating stack depth during execution
    private int calculateStackLimit(Method method) {
        int maxStackDepth = 0;
        for (var inst : method.getInstructions()) {
            int depth = getInstructionMaxStackDepth(inst);
            maxStackDepth = Math.max(maxStackDepth, depth);
        }
        return Math.max(1, maxStackDepth);
    }

    private int getStackDepth(Element element) {
        if (element instanceof LiteralElement) {
            return 1;
        } else if (element instanceof ArrayOperand) {
            return 2;
        } else if (element instanceof Operand) {
            return 1;
        }
        return 0;
    }

    private int getInstructionMaxStackDepth(Instruction inst) {
        if (inst instanceof AssignInstruction assign) {
            var lhs = assign.getDest();
            var rhs = assign.getRhs();
            if (lhs instanceof ArrayOperand) {
                return 2 + getInstructionMaxStackDepth(rhs);
            } else {
                return getInstructionMaxStackDepth(rhs);
            }
        } else if (inst instanceof SingleOpInstruction singleOp) {
            return getStackDepth(singleOp.getSingleOperand());
        } else if (inst instanceof BinaryOpInstruction binOp) {
            var left = binOp.getLeftOperand();
            var right = binOp.getRightOperand();
            return Math.max(getStackDepth(left), 1 + getStackDepth(right));
        } else if (inst instanceof UnaryOpInstruction unaryOp) {
            return 1 + getStackDepth(unaryOp.getOperand());
        } else if (inst instanceof CallInstruction call) {
            boolean isStatic = call instanceof InvokeStaticInstruction;
            boolean isNew = call instanceof NewInstruction;
            int baseDepth = 0;
            if (isNew) {
                baseDepth = 1;
            } else if (!isStatic) {
                baseDepth = 1;
            }
            int maxDepth = baseDepth;
            var args = call.getArguments();
            if (args != null) {
                for (int i = 0; i < args.size(); i++) {
                    int argDepth = getStackDepth(args.get(i));
                    maxDepth = Math.max(maxDepth, baseDepth + i + argDepth);
                }
            }
            return maxDepth;
        } else {
            if (inst instanceof GetFieldInstruction) {
                return 1;
            } else if (inst instanceof PutFieldInstruction) {
                return 2;
            } else if (inst instanceof ReturnInstruction ret) {
                if (ret.getOperand().isPresent()) {
                    return getStackDepth(ret.getOperand().get());
                }
                return 0;
            } else if (inst instanceof CondBranchInstruction condBranch) {
                var condArgs = condBranch.getOperands();
                int maxDepth = 0;
                if (condArgs != null) {
                    for (int i = 0; i < condArgs.size(); i++) {
                        int argDepth = getStackDepth(condArgs.get(i));
                        maxDepth = Math.max(maxDepth, i + argDepth);
                    }
                }
                return maxDepth;
            }
        }
        return 0;
    }

    private String generateNew(NewInstruction newInst) {
        var code = new StringBuilder();
        var type = newInst.getReturnType();
        if (type instanceof ArrayType arrayType) {
            var size = newInst.getArguments().getFirst();
            code.append(apply(size));
            code.append("newarray int").append(NL);
        } else if (type instanceof ClassType classType) {
            var className = classType.getName();
            var fullClassName = types.getFullClassName(className);
            code.append("new ").append(fullClassName).append(NL);
        }
        return code.toString();
    }

    private String generateCall(CallInstruction call) {
        if (call instanceof ArrayLengthInstruction arrayLength) {
            return generateArrayLength(arrayLength);
        }
        var code = new StringBuilder();

        // 1. Load receiver (if not static)
        if (!(call instanceof InvokeStaticInstruction)) {
            code.append(apply(call.getCaller()));
        }

        // 2. Load arguments
        for (var arg : call.getArguments()) {
            code.append(apply(arg));
        }

        // Get invocation instruction
        String inst = "invokevirtual";
        if (call instanceof InvokeStaticInstruction) {
            inst = "invokestatic";
        } else if (call instanceof InvokeSpecialInstruction) {
            inst = "invokespecial";
        }

        // Get class name
        String className = "";
        var caller = call.getCaller();
        if (caller.getType() instanceof ClassType classType) {
            className = types.getFullClassName(classType.getName());
        } else if (caller instanceof Operand) {
            className = types.getFullClassName(((Operand) caller).getName());
        }

        // Get method name
        String methodName = "";
        if (call.getMethodName() instanceof LiteralElement literal) {
            methodName = literal.getLiteral().replace("\"", "");
        } else if (call.getMethodName() instanceof Operand op) {
            methodName = op.getName();
        }

        // Get parameters and return type
        String params;
        if (call instanceof InvokeStaticInstruction) {
            params = call.getArguments().stream()
                    .map(arg -> types.getTypeDescriptor(arg.getType()))
                    .collect(Collectors.joining());
        } else {
            params = resolveMethodParams(call);
        }
        var returnType = types.getTypeDescriptor(call.getReturnType());

        code.append(inst).append(" ")
                .append(className).append("/").append(methodName)
                .append("(").append(params).append(")").append(returnType).append(NL);

        return code.toString();
    }

    private String resolveMethodParams(CallInstruction call) {
        var caller = call.getCaller();
        var callerType = caller.getType();
        String className;
        if (callerType instanceof ClassType ct) {
            className = ct.getName();
        } else if (caller instanceof Operand op) {
            className = op.getName();
        } else {
            return call.getArguments().stream()
                    .map(arg -> types.getTypeDescriptor(arg.getType()))
                    .collect(Collectors.joining());
        }

        String methodName;
        if (call.getMethodName() instanceof LiteralElement literal) {
            methodName = literal.getLiteral().replace("\"", "");
        } else if (call.getMethodName() instanceof Operand op) {
            methodName = op.getName();
        } else {
            return call.getArguments().stream()
                    .map(arg -> types.getTypeDescriptor(arg.getType()))
                    .collect(Collectors.joining());
        }

        try {
            var fullClassName = types.getFullClassName(className);
            var javaName = fullClassName.replace('/', '.');
            var targetClass = Class.forName(javaName);
            for (var method : targetClass.getMethods()) {
                if (method.getName().equals(methodName) && method.getParameterCount() == call.getArguments().size()) {
                    var paramTypes = method.getParameterTypes();
                    return Arrays.stream(paramTypes)
                            .map(t -> {
                                if (t.isArray()) {
                                    return t.getName().replace('.', '/');
                                }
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
        } catch (Exception e) {
            // Fall through to use argument types
        }
        return call.getArguments().stream()
                .map(arg -> types.getTypeDescriptor(arg.getType()))
                .collect(Collectors.joining());
    }

    private String generateGetField(GetFieldInstruction getField) {
        var code = new StringBuilder();
        code.append(apply(getField.getObject()));

        String className = "";
        var object = getField.getObject();
        if (object.getType() instanceof ClassType classType) {
            className = types.getFullClassName(classType.getName());
        } else {
            className = types.getFullClassName(object.getName());
        }

        var fieldName = getField.getField().getName();
        var fieldType = types.getTypeDescriptor(getField.getField().getType());

        code.append("getfield ").append(className).append("/").append(fieldName).append(" ").append(fieldType).append(NL);
        return code.toString();
    }

    private String generatePutField(PutFieldInstruction putField) {
        var code = new StringBuilder();
        code.append(apply(putField.getObject()));
        code.append(apply(putField.getValue()));

        String className = "";
        var object = putField.getObject();
        if (object.getType() instanceof ClassType classType) {
            className = types.getFullClassName(classType.getName());
        } else {
            className = types.getFullClassName(object.getName());
        }

        var fieldName = putField.getField().getName();
        var fieldType = types.getTypeDescriptor(putField.getField().getType());

        code.append("putfield ").append(className).append("/").append(fieldName).append(" ").append(fieldType).append(NL);
        return code.toString();
    }

    private String generateComparison(String branchInst) {
        var labelTrue = "cmp_true_" + utils.nextLabel();
        var labelEnd = "cmp_end_" + utils.nextLabel();
        return branchInst + " " + labelTrue + NL +
               "ldc 0" + NL +
               "goto " + labelEnd + NL +
               labelTrue + ":" + NL +
               "ldc 1" + NL +
               labelEnd + ":" + NL;
    }

    private String generateArrayOperand(ArrayOperand arrayOp) {
        var code = new StringBuilder();
        
        // 1. Load array reference
        var reg = currentMethod.getVarTable().get(arrayOp.getName());
        code.append(types.getLoad(reg)).append(NL);
        
        // 2. Load index
        var index = arrayOp.getIndexOperands().getFirst();
        code.append(apply(index));
        
        // 3. Load element
        var type = arrayOp.getType();
        var arrayLoad = types.getTypePrefix(type) + "aload";
        code.append(arrayLoad).append(NL);
        
        return code.toString();
    }

    private String generateGoto(GotoInstruction inst) {
        return "goto " + inst.getLabel() + NL;
    }

    private String generateSingleOpCond(SingleOpCondInstruction inst) {
        var code = new StringBuilder();
        code.append(apply(inst.getCondition().getSingleOperand()));
        code.append("ifne ").append(inst.getLabel()).append(NL);
        return code.toString();
    }

    private String generateOpCond(OpCondInstruction inst) {
        var code = new StringBuilder();
        var opInst = inst.getCondition();
        if (opInst instanceof BinaryOpInstruction binOp) {
            var left = binOp.getLeftOperand();
            var right = binOp.getRightOperand();
            var opType = binOp.getOperation().getOpType();

            // Optimize when comparing against literal 0
            if (left instanceof LiteralElement litLeft && isZero(litLeft)) {
                code.append(apply(right));
                code.append(zeroBranchInstFlipped(opType)).append(" ").append(inst.getLabel()).append(NL);
            } else if (right instanceof LiteralElement litRight && isZero(litRight)) {
                code.append(apply(left));
                code.append(zeroBranchInst(opType)).append(" ").append(inst.getLabel()).append(NL);
            } else {
                code.append(apply(left));
                code.append(apply(right));
                var branchInst = switch (opType) {
                    case LTH -> "if_icmplt";
                    case LTE -> "if_icmple";
                    case GTH -> "if_icmpgt";
                    case GTE -> "if_icmpge";
                    case EQ -> "if_icmpeq";
                    case NEQ -> "if_icmpne";
                    default -> throw new NotImplementedException(opType);
                };
                code.append(branchInst).append(" ").append(inst.getLabel()).append(NL);
            }
        } else if (opInst instanceof UnaryOpInstruction unaryOp
                && unaryOp.getOperation().getOpType() == OperationType.LOGICAL_NOT) {
            code.append(apply(unaryOp.getOperand()));
            code.append("ifeq ").append(inst.getLabel()).append(NL);
        } else {
            throw new NotImplementedException(opInst.getClass().getSimpleName());
        }
        return code.toString();
    }

    private boolean isZero(LiteralElement literal) {
        try {
            return Integer.parseInt(literal.getLiteral()) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private String zeroBranchInst(OperationType opType) {
        return switch (opType) {
            case LTH -> "iflt";
            case LTE -> "ifle";
            case GTH -> "ifgt";
            case GTE -> "ifge";
            case EQ -> "ifeq";
            case NEQ -> "ifne";
            default -> throw new NotImplementedException(opType);
        };
    }

    private String zeroBranchInstFlipped(OperationType opType) {
        return switch (opType) {
            case LTH -> "ifgt";
            case LTE -> "ifge";
            case GTH -> "iflt";
            case GTE -> "ifle";
            case EQ -> "ifeq";
            case NEQ -> "ifne";
            default -> throw new NotImplementedException(opType);
        };
    }

    private String generateArrayLength(ArrayLengthInstruction inst) {
        var code = new StringBuilder();
        code.append(apply(inst.getCaller()));
        code.append("arraylength").append(NL);
        return code.toString();
    }

    private String generateUnaryOp(UnaryOpInstruction inst) {
        var code = new StringBuilder();
        code.append(apply(inst.getOperand()));
        var opType = inst.getOperation().getOpType();
        if (Objects.requireNonNull(opType) == OperationType.LOGICAL_NOT) {
            code.append("ldc 1").append(NL).append("ixor").append(NL);
        } else {
            throw new NotImplementedException(opType);
        }
        return code.toString();
    }
}