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
        // Initialize everytime we start a method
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
    }


    private String apply(TreeNode node) {
        var code = new StringBuilder();

        // Print the corresponding OLLIR code as a comment
        //code.append("; ").append(node).append(NL);

        code.append(generators.apply(node));

        return code.toString();
    }

    public List<Report> getReports() {
        return reports;
    }

    public String build() {

        // This way, build is idempotent
        if (code == null) {
            code = apply(ollirResult.getOllirClass());
        }

        return code;
    }


    private String generateClassUnit(ClassUnit classUnit) {

        var code = new StringBuilder();

        // generate class name
        var nameWithPackage = ollirResult.getOllirClass().getClassFullyQualifiedName().replace('.', '/');
        code.append(".class public ").append(nameWithPackage).append(NL);

        // TODO: When you support 'extends', this must be updated
        var superClassName = ollirResult.getOllirClass().getSuperClass();
        var fullSuperClass = types.getFullClassName(superClassName);

        code.append(".super ").append(fullSuperClass).append(NL);

        // generate field declarations
        for (var field : classUnit.getFields()) {
            var fieldName = field.getFieldName();
            var fieldTypeObj = field.getFieldType();
            var fieldType = types.getTypeDescriptor(fieldTypeObj);
            var fieldLine = ".field public '" + fieldName + "' " + fieldType;
            code.append(fieldLine).append(NL);
        }

        // generate a single constructor method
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

        // generate code for all other methods
        for (var method : ollirResult.getOllirClass().getMethods()) {

            // Ignore constructor, since there is always one constructor
            // that receives no arguments, and has been already added previously
            if (method.isConstructMethod()) {
                continue;
            }

            code.append(apply(method));
        }

        return code.toString();
    }

    private String generateMethod(Method method) {
        //System.out.println("STARTING METHOD " + method.getMethodName());
        // set method
        currentMethod = method;

        // Initialize utils, to have fresh labels
        utils = new OptUtils(null);

        var code = new StringBuilder();

        // TODO: Modifier is hard-coded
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

        code.append(".end method\n");
        //System.out.println("METHOD:\n" + code);
        // unset method
        currentMethod = null;
        //System.out.println("ENDING METHOD " + method.getMethodName());
        return code.toString();
    }

    private String generateAssign(AssignInstruction assign) {
        try {
            isInsideAssignment = true;


            var code = new StringBuilder();

            // store value in the stack in destination
            var lhs = assign.getDest();

            // generate code for loading what's on the right
            code.append(apply(assign.getRhs()));


            // Assume Operand
            var operand = (Operand) lhs;


            // get register
            var reg = currentMethod.getVarTable().get(operand.getName());

            code.append(types.getStore(reg)).append(NL);

            return code.toString();
        } finally {
            isInsideAssignment = false;
        }
    }

    private String generateSingleOp(SingleOpInstruction singleOp) {
        return apply(singleOp.getSingleOperand());
    }

    private String generateLiteral(LiteralElement literal) {
        return "ldc " + literal.getLiteral() + NL;
    }

    private String generateOperand(Operand operand) {
        // get register
        var reg = currentMethod.getVarTable().get(operand.getName());

        return types.getLoad(reg) + NL;
    }


    private String generateBinaryOp(BinaryOpInstruction binaryOp) {

        var code = new StringBuilder();

        // load values on the left and on the right
        code.append(apply(binaryOp.getLeftOperand()));
        code.append(apply(binaryOp.getRightOperand()));


        var typePrefix = types.getTypePrefix(binaryOp.getOperation().getTypeInfo());

        // apply operation
        var op = switch (binaryOp.getOperation().getOpType()) {
            case ADD -> "add";
            case MUL -> "mul";
            default -> throw new NotImplementedException(binaryOp.getOperation().getOpType());
        };

        code.append(typePrefix).append(op).append(NL);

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
            return getStackDepth(unaryOp.getOperand());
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
        var params = call.getArguments().stream()
                .map(arg -> types.getTypeDescriptor(arg.getType()))
                .collect(Collectors.joining());
        var returnType = types.getTypeDescriptor(call.getReturnType());

        code.append(inst).append(" ")
                .append(className).append("/").append(methodName)
                .append("(").append(params).append(")").append(returnType).append(NL);

        return code.toString();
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
}