package pt.up.fe.comp2026.optimization;

import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.ollir.JmmOptimization;
import pt.up.fe.comp.jmm.ollir.OllirResult;


import pt.up.fe.comp2026.CompilerConfig;

import java.util.Collections;

public class JmmOptimizationImpl implements JmmOptimization {

    @Override
    public OllirResult toOllir(JmmSemanticsResult semanticsResult) {

        try {
            // Create visitor that will generate the OLLIR code
            var visitor = new OllirGeneratorVisitor(semanticsResult.getSymbolTable());

            // Visit the AST and obtain OLLIR code
            var ollirCode = visitor.visit(semanticsResult.getRootNode());

            System.out.println("\nOLLIR:\n" + ollirCode);

            return new OllirResult(semanticsResult, ollirCode, Collections.emptyList());
        } catch (Exception e) {
            System.err.println("ERROR: " + e.getMessage());
            e.printStackTrace();
            throw e;
        }
    }

    @Override
    public JmmSemanticsResult transformAst(JmmSemanticsResult semanticsResult) {

        if (!CompilerConfig.getOptimize(semanticsResult.config())) {
            return semanticsResult;
        }

        var root = semanticsResult.getRootNode();

        boolean changed;
        do {
            changed = false;

            var folding = new ConstantFoldingVisitor();
            folding.visit(root);
            changed |= folding.isModified();

            var propagation = new ConstantPropagationVisitor();
            propagation.visit(root);
            changed |= propagation.isModified();

            var branchElim = new BranchEliminationVisitor();
            branchElim.visit(root);
            changed |= branchElim.isModified();

            var deadCode = new DeadCodeEliminationVisitor(semanticsResult.getSymbolTable());
            deadCode.visit(root);
            changed |= deadCode.isModified();
        } while (changed);

        return semanticsResult;
    }

    @Override
    public OllirResult transformOllir(OllirResult ollirResult) {

        if (ollirResult.config().getOrDefault("debug", "false").equals("true")) {
            System.out.println("OLLIR CODE:");
            System.out.println(ollirResult.getOllirCode());
        }

        //TODO: Do your OLLIR-based optimizations here
        String regAllocStr = ollirResult.config().get("registerAllocation");
        if (regAllocStr != null) {
            int rValue = Integer.parseInt(regAllocStr);
            var reports = RegisterAllocator.allocate(ollirResult.getOllirClass(), rValue);
            if (!reports.isEmpty()) {
                ollirResult.reports().addAll(reports);
            }
        }

        return ollirResult;
    }

}
