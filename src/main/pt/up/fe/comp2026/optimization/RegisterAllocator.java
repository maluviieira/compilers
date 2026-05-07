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
        Map<String, Instruction> labels = method.getLabels();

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
        List<Set<Integer>> succ = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            use.add(new HashSet<>());
            def.add(new HashSet<>());
            succ.add(new HashSet<>());
        }

        for (int i = 0; i < n; i++) {
            Instruction inst = instructions.get(i);
            analyzeInstruction(inst, use.get(i), def.get(i));
            buildSuccessors(inst, i, n, instructions, labels, succ.get(i));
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
                for (int sIdx : succ.get(i)) {
                    newOut.addAll(inSets.get(sIdx));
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
            List<String> outList = new ArrayList<>(outSets.get(i));
            for (int j = 0; j < outList.size(); j++) {
                for (int k = j + 1; k < outList.size(); k++) {
                    String vj = outList.get(j);
                    String vk = outList.get(k);
                    if (localVarSet.contains(vj) && localVarSet.contains(vk)) {
                        interference.get(vj).add(vk);
                        interference.get(vk).add(vj);
                    }
                }
            }
            for (String d : def.get(i)) {
                if (!localVarSet.contains(d))
                    continue;
                for (String o : outSets.get(i)) {
                    if (!localVarSet.contains(o))
                        continue;
                    if (!d.equals(o)) {
                        interference.get(d).add(o);
                        interference.get(o).add(d);
                    }
                }
            }
        }

        List<String> sortedVars = new ArrayList<>(allVarNames);
        sortedVars.sort(Comparator.comparingInt(v -> interference.get(v).size()));
        Collections.reverse(sortedVars);

        Map<String, Integer> colorMap = new HashMap<>();
        for (String varName : sortedVars) {
            Set<Integer> usedColors = new HashSet<>();
            for (String neighbor : interference.get(varName)) {
                Integer c = colorMap.get(neighbor);
                if (c != null) {
                    usedColors.add(c);
                }
            }
            int color = 0;
            while (usedColors.contains(color)) {
                color++;
            }
            colorMap.put(varName, color);
        }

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

    private static void buildSuccessors(Instruction inst, int idx, int n,
            List<Instruction> instructions, Map<String, Instruction> labels,
            Set<Integer> succ) {
        switch (inst.getInstType()) {
            case RETURN:
                break;
            case GOTO:
                GotoInstruction gotoInst = (GotoInstruction) inst;
                String gotoLabel = gotoInst.getLabel();
                if (gotoLabel != null && labels.containsKey(gotoLabel)) {
                    Instruction target = labels.get(gotoLabel);
                    int tIdx = instructions.indexOf(target);
                    if (tIdx >= 0)
                        succ.add(tIdx);
                }
                break;
            case BRANCH:
                CondBranchInstruction branch = (CondBranchInstruction) inst;
                if (idx + 1 < n)
                    succ.add(idx + 1);
                String branchLabel = branch.getLabel();
                if (branchLabel != null && labels.containsKey(branchLabel)) {
                    Instruction target = labels.get(branchLabel);
                    int tIdx = instructions.indexOf(target);
                    if (tIdx >= 0)
                        succ.add(tIdx);
                }
                break;
            default:
                if (idx + 1 < n)
                    succ.add(idx + 1);
                break;
        }
    }

    private static void analyzeInstruction(Instruction inst, Set<String> use, Set<String> def) {
        switch (inst.getInstType()) {
            case ASSIGN:
                AssignInstruction assign = (AssignInstruction) inst;
                Element dest = assign.getDest();
                if (dest instanceof Operand op && !op.getName().equals("this")) {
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
        if (elem instanceof Operand op) {
            String name = op.getName();
            if (!name.equals("this")) {
                use.add(name);
            }
        }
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
