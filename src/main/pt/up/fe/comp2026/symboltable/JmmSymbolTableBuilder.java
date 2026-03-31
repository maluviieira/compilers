package pt.up.fe.comp2026.symboltable;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Visibility;
import pt.up.fe.comp.jmm.analysis.table.reflection.Importer;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp.jmm.utils.Attributes;
import pt.up.fe.comp2026.ast.NodeUtils;
import pt.up.fe.comp2026.ast.TypeUtils;
import pt.up.fe.comp2026.jmm.ast.JmmAttributes;
import pt.up.fe.specs.util.SpecsCheck;

import java.util.*;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

public class JmmSymbolTableBuilder {

    private final JmmNode root;
    private final Importer importer;
    public String className;
    public String superName;
    private final List<Report> reports;
    private final List<String> imports;
    private final Map<String, String> declaredClasses;

    private JmmSymbolTableBuilder(JmmNode root) {
        this.root = root;
        reports = new ArrayList<>();
        imports = new ArrayList<>();
        declaredClasses = new HashMap<>();
        this.importer = Importer.fromThisClassPath();
    }

    private static Report newError(JmmNode node, String message) {
        return Report.newError(
                Stage.SEMANTIC,
                NodeUtils.getLine(node),
                NodeUtils.getColumn(node),
                message,
                null);
    }

    public static SymbolTableBuilderResult build(JmmNode root) {
        return new JmmSymbolTableBuilder(root).buildInternal();
    }

    private SymbolTableBuilderResult buildInternal() {

        var packageDecl = root.getChildren(PACKAGE_DECL).isEmpty() 
            ? null 
            : root.getChildren(PACKAGE_DECL).getFirst();
        var packagePath = packageDecl != null 
            ? String.join(".", packageDecl.getObjectAsList("path", String.class)) 
            : "";

        for (var importNode : root.getChildren(IMPORT_DECL)) {
            var importPath = getImportPath(importNode);
            addImport(importPath);
        }

        var classDecl = root.getObject("classNode", JmmNode.class);
        SpecsCheck.checkArgument(CLASS_DECL.check(classDecl), () -> "Expected a class declaration: " + classDecl);

        this.className = classDecl.get("name");
        var fullyQualifiedName = packagePath.isEmpty() ? className : packagePath + "." + className;

        if (declaredClasses.containsKey(className)) {
            reports.add(newError(root, "'" + className + "' is already defined in this compilation unit"));
        }
        declaredClasses.put(className, fullyQualifiedName);

        this.superName = classDecl.getOptional("superClass").orElse(null);

        var fields = buildFields(classDecl);
        var methods = buildMethods(classDecl);

        var symbolTable = new JmmSymbolTable(imports, fullyQualifiedName, superName, fields, methods, importer);

        return new SymbolTableBuilderResult(symbolTable, reports);
    }

    private String getImportPath(JmmNode importNode) {
        var pathOpt = importNode.getOptional("importPath");
        if (pathOpt.isPresent()) {
            var path = importNode.getObjectAsList("importPath", String.class);
            return String.join(".", path);
        }
        return "";
    }

    private List<Symbol> buildFields(JmmNode classDecl) {
        return classDecl.getChildren(VAR_DECL).stream()
                .map(this::buildField)
                .toList();
    }

    private Symbol buildField(JmmNode varDecl) {
        var typeNode = varDecl.getObject("typeNode", JmmNode.class);
        var type = TypeUtils.convertType(typeNode);
        var name = varDecl.get("name");
        return new Symbol(type, name);
    }

    private List<MethodSymbol> buildMethods(JmmNode classDecl) {
        return classDecl.getChildren(METHOD_DECL).stream()
                .map(this::buildMethod)
                .toList();
    }

    private MethodSymbol buildMethod(JmmNode method) {
        var methodName = method.get("methodName");

        JmmType returnType;
        var returnTypeNodeOpt = method.getOptional("returnType");
        if (returnTypeNodeOpt.isPresent()) {
            var returnTypeNode = method.getObject("returnType", JmmNode.class);
            returnType = TypeUtils.convertType(returnTypeNode);
        } else {
            returnType = JmmPrimitiveType.VOID;
        }

        var params = buildParams(method);
        var locals = buildLocals(method);

        var visibility = Visibility.PUBLIC;
        var isStatic = false;

        return new MethodSymbol(methodName, returnType, params, locals, isStatic, visibility);
    }

    private List<Symbol> buildParams(JmmNode method) {
        var params = new ArrayList<Symbol>();
        for (var child : method.getChildren()) {
            if (child.getKind().toString().equals("PARAM_LIST")) {
                for (var param : child.getChildren()) {
                    if (PARAM.check(param)) {
                        var typeNode = param.getObject("typeNode", JmmNode.class);
                        var type = TypeUtils.convertType(typeNode);
                        var name = param.get("name");
                        params.add(new Symbol(type, name));
                    }
                }
            }
        }
        return params;
    }

    private List<Symbol> buildLocals(JmmNode method) {
        return method.getChildren(VAR_DECL).stream()
                .map(this::buildField)
                .toList();
    }

    private void addImport(String importDecl) {
        imports.add(importDecl);
    }

}
