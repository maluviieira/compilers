package pt.up.fe.comp2026.optimization;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.ReportType;
import pt.up.fe.comp.jmm.report.Stage;

import java.util.*;
import java.util.stream.Collectors;

public class RegisterAllocator {

    public static List<Report> allocate(ClassUnit classUnit, int rValue) {
        List<Report> reports = new ArrayList<>();

        if (rValue != -1) {
            classUnit.buildCFGs();
        }

        for (Method method : classUnit.getMethods()) {
            if (method.isConstructMethod())
                continue;
            var result = allocateMethod(method, rValue);
            if (result != null && rValue > 0) {
                int budget = rValue;
                if (result.maxRegUsed > budget) {
                    int baseRegs = getBaseRegCount(method);
                    int minRValue = result.minRegsNeeded - baseRegs;
                    reports.add(new Report(ReportType.ERROR, Stage.LLIR_OPTIMIZATION, -1, -1,
                            "Register allocation failed: method '" + method.getMethodName()
                                    + "' needs at least -r=" + (minRValue > 0 ? minRValue : 1)
                                    + " locals, but got -r=" + (budget - baseRegs)));
                }
            }
        }

        return reports;
    }

    private static int getBaseRegCount(Method method) {
        return (method.isStaticMethod() ? 0 : 1) + method.getParams().size();
    }

    private static AllocationResult allocateMethod(Method method, int rValue) {
        if (rValue == -1)
            return null;

        Map<String, Descriptor> varTable = method.getVarTable();
        List<Instruction> instructions = method.getInstructions();

        Set<String> paramNames = new HashSet<>();
        for (Element param : method.getParams()) {
            if (param instanceof Operand op) {
                paramNames.add(op.getName());
            }
        }

        List<String> allVarNames = varTable.keySet().stream()
                .filter(name -> !name.equals("this"))
                .filter(name -> !paramNames.contains(name))
                .collect(Collectors.toList());

        if (allVarNames.isEmpty())
            return null;

        Set<String> localVarSet = new HashSet<>(allVarNames);

        int n = instructions.size();
        List<Set<String>> use = new ArrayList<>();
        List<Set<String>> def = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            use.add(new HashSet<>());
            def.add(new HashSet<>());
        }

        for (int i = 0; i < n; i++) {
            analyzeInstruction(instructions.get(i), use.get(i), def.get(i));
        }

        List<Set<String>> inSets = new ArrayList<>();
        List<Set<String>> outSets = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            inSets.add(new HashSet<>());
            outSets.add(new HashSet<>());
        }

        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = n - 1; i >= 0; i--) {
                Set<String> newOut = new HashSet<>();
                for (Instruction succ : instructions.get(i).getSuccessorsAsInst()) {
                    int sIdx = instructions.indexOf(succ);
                    if (sIdx >= 0) {
                        newOut.addAll(inSets.get(sIdx));
                    }
                }
                Set<String> newIn = new HashSet<>(use.get(i));
                Set<String> outMinusDef = new HashSet<>(newOut);
                outMinusDef.removeAll(def.get(i));
                newIn.addAll(outMinusDef);
                if (!newIn.equals(inSets.get(i)) || !newOut.equals(outSets.get(i))) {
                    changed = true;
                    inSets.set(i, newIn);
                    outSets.set(i, newOut);
                }
            }
        }

        Map<String, Set<String>> interference = new HashMap<>();
        for (String varName : allVarNames) {
            interference.put(varName, new HashSet<>());
        }

        for (int i = 0; i < n; i++) {
            Set<String> combined = new HashSet<>(def.get(i));
            combined.addAll(outSets.get(i));
            List<String> vars = new ArrayList<>(combined);
            for (int j = 0; j < vars.size(); j++) {
                for (int k = j + 1; k < vars.size(); k++) {
                    String vj = vars.get(j);
                    String vk = vars.get(k);
                    if (localVarSet.contains(vj) && localVarSet.contains(vk)) {
                        interference.get(vj).add(vk);
                        interference.get(vk).add(vj);
                    }
                }
            }
        }

        Map<String, Integer> colorMap = colorGraph(allVarNames, interference, rValue);

        int minColors = colorMap.values().stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
        int baseReg = getBaseRegCount(method);

        for (Map.Entry<String, Integer> entry : colorMap.entrySet()) {
            Descriptor desc = varTable.get(entry.getKey());
            if (desc != null) {
                desc.setVirtualReg(baseReg + entry.getValue());
            }
        }

        int maxReg = varTable.values().stream()
                .mapToInt(Descriptor::getVirtualReg)
                .max()
                .orElse(0);

        return new AllocationResult(maxReg, baseReg + minColors);
    }

    private static void analyzeInstruction(Instruction inst, Set<String> use, Set<String> def) {
        switch (inst.getInstType()) {
            case ASSIGN:
                AssignInstruction assign = (AssignInstruction) inst;
                Element dest = assign.getDest();
                if (dest instanceof ArrayOperand arrayDest) {
                    addElementUse(arrayDest, use);
                } else if (dest instanceof Operand op && !op.getName().equals("this")) {
                    def.add(op.getName());
                }
                analyzeRhs(assign.getRhs(), use, def);
                break;
            case BINARYOPER:
                BinaryOpInstruction binOp = (BinaryOpInstruction) inst;
                addElementUse(binOp.getLeftOperand(), use);
                addElementUse(binOp.getRightOperand(), use);
                break;
            case UNARYOPER:
                SingleOpInstruction unary = (SingleOpInstruction) inst;
                addElementUse(unary.getSingleOperand(), use);
                break;
            case RETURN:
                ReturnInstruction ret = (ReturnInstruction) inst;
                ret.getOperand().ifPresent(op -> addElementUse(op, use));
                break;
            case BRANCH:
                CondBranchInstruction branch = (CondBranchInstruction) inst;
                Instruction cond = branch.getCondition();
                if (cond != null) {
                    analyzeInstruction(cond, use, def);
                }
                for (Element elem : branch.getOperands()) {
                    addElementUse(elem, use);
                }
                break;
            case CALL:
                CallInstruction call = (CallInstruction) inst;
                for (Element arg : call.getArguments()) {
                    addElementUse(arg, use);
                }
                Element caller = call.getCaller();
                if (caller != null) {
                    addElementUse(caller, use);
                }
                break;
            case PUTFIELD:
                PutFieldInstruction putfield = (PutFieldInstruction) inst;
                addElementUse(putfield.getObject(), use);
                addElementUse(putfield.getField(), use);
                addElementUse(putfield.getValue(), use);
                break;
            case GETFIELD:
                GetFieldInstruction getfield = (GetFieldInstruction) inst;
                addElementUse(getfield.getObject(), use);
                addElementUse(getfield.getField(), use);
                break;
            default:
                break;
        }
    }

    private static void analyzeRhs(Instruction rhs, Set<String> use, Set<String> def) {
        if (rhs == null)
            return;
        switch (rhs.getInstType()) {
            case BINARYOPER:
                BinaryOpInstruction binOp = (BinaryOpInstruction) rhs;
                addElementUse(binOp.getLeftOperand(), use);
                addElementUse(binOp.getRightOperand(), use);
                break;
            case UNARYOPER:
                SingleOpInstruction unary = (SingleOpInstruction) rhs;
                addElementUse(unary.getSingleOperand(), use);
                break;
            case CALL:
                CallInstruction call = (CallInstruction) rhs;
                for (Element arg : call.getArguments()) {
                    addElementUse(arg, use);
                }
                Element caller = call.getCaller();
                if (caller != null) {
                    addElementUse(caller, use);
                }
                break;
            case ASSIGN:
                analyzeRhs(((AssignInstruction) rhs).getRhs(), use, def);
                break;
            case NOPER:
                SingleOpInstruction nop = (SingleOpInstruction) rhs;
                addElementUse(nop.getSingleOperand(), use);
                break;
            default:
                break;
        }
    }

    private static void addElementUse(Element elem, Set<String> use) {
        if (elem == null)
            return;
        if (elem instanceof ArrayOperand arrayOp) {
            if (!arrayOp.getName().equals("this")) {
                use.add(arrayOp.getName());
            }
            for (Element index : arrayOp.getIndexOperands()) {
                addElementUse(index, use);
            }
        } else if (elem instanceof Operand op) {
            if (!op.getName().equals("this")) {
                use.add(op.getName());
            }
        }
    }

    private static Map<String, Integer> colorGraph(
            List<String> allVarNames,
            Map<String, Set<String>> interference,
            int k) {
        Map<String, Set<String>> workGraph = new HashMap<>();
        for (String var : allVarNames) {
            workGraph.put(var, new HashSet<>(interference.get(var)));
        }

        Deque<String> stack = new ArrayDeque<>();
        Set<String> removed = new HashSet<>();

        int effectiveK = (k > 0) ? k : Integer.MAX_VALUE;

        while (removed.size() < allVarNames.size()) {
            String candidate = null;
            for (String var : allVarNames) {
                if (removed.contains(var))
                    continue;
                int degree = 0;
                for (String neighbor : workGraph.get(var)) {
                    if (!removed.contains(neighbor))
                        degree++;
                }
                if (degree < effectiveK) {
                    candidate = var;
                    break;
                }
            }

            if (candidate == null) {
                candidate = allVarNames.stream()
                        .filter(v -> !removed.contains(v))
                        .findFirst()
                        .orElseThrow();
            }

            stack.push(candidate);
            removed.add(candidate);
        }

        Map<String, Integer> colorMap = new HashMap<>();
        while (!stack.isEmpty()) {
            String var = stack.pop();
            Set<Integer> usedColors = new HashSet<>();
            for (String neighbor : interference.get(var)) {
                Integer c = colorMap.get(neighbor);
                if (c != null) {
                    usedColors.add(c);
                }
            }
            int color = 0;
            while (usedColors.contains(color)) {
                color++;
            }
            colorMap.put(var, color);
        }

        return colorMap;
    }

    private static class AllocationResult {
        final int maxRegUsed;
        final int minRegsNeeded;

        AllocationResult(int maxRegUsed, int minRegsNeeded) {
            this.maxRegUsed = maxRegUsed;
            this.minRegsNeeded = minRegsNeeded;
        }
    }
}
