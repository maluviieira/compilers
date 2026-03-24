package pt.up.fe.comp2026.symboltable;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.Symbol;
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
import pt.up.fe.comp2026.jmm.ast.JmmAttributes.*;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;

import pt.up.fe.comp2026.jmm.ast.JmmKind;
import pt.up.fe.specs.util.SpecsCheck;

import java.util.*;



public class JmmSymbolTableBuilder {

    private final JmmNode root;
    private final Importer importer;
    public String className;
    private final List<Report> reports;
    private final List<String> imports;
    private final List<Symbol> fields;
    private final Map<String, String> declaredClasses;

    /**
     * Only build() can create new instances, this ensures that each instance is used only once,
     * and we do not have to worry about "cleaning state".
     */
    private JmmSymbolTableBuilder(JmmNode root) {
        this.root = root;
        reports = new ArrayList<>();
        imports = new ArrayList<>();
        fields = new ArrayList<>();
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

        var packageDecl = root.getChildren(PACKAGE_DECL).getFirst();
        var packagePathList = packageDecl.getObjectAsList("path", String.class);
        var packagePath = String.join(".", packagePathList);

        var classDecl = root.getObject("classNode", JmmNode.class);
        SpecsCheck.checkArgument(CLASS_DECL.check(classDecl), () -> "Expected a class declaration: " + classDecl);

        this.className = classDecl.get("name");
        var fullyQualifiedName = packagePath + "." + className;

        // Check if className is available
        if (declaredClasses.containsKey(className)) {
            reports.add(newError(root, "'" + className + "' is already defined in this compilation unit"));
        }
        declaredClasses.put(className, fullyQualifiedName);

        // FIELDS
        // 1. get all var_decl children of the class declaration
        var fieldNodes = classDecl.getChildren(VAR_DECL);

        // 2. map those nodes to symbol objects
        for (var node : fieldNodes) {
            String name = node.get("name");
            JmmNode typeNode = node.getChild(0);
            JmmType type = TypeUtils.convertType(typeNode);

            this.fields.add(new Symbol(type, name));
        }

        // IMPORTS
        var importNodes = root.getChildren(IMPORT_DECL);
        for (var node : importNodes) {
            List<String> importPathList = node.getObjectAsList("name", String.class);
            String fullImport = String.join(".", importPathList);

            this.imports.add(fullImport);
        }

        for (String fullImport : imports){
            boolean exists = importer.inClassPath(fullImport);
            boolean isImplicit = importer.isImplicitImport(fullImport);
            if (!exists && !isImplicit) {
                reports.add(newError(root, "Import '" + fullImport + "' not found in classpath"));
            }

        }

        var methods = buildMethods(classDecl);

        var symbolTable = new JmmSymbolTable(this.imports, fullyQualifiedName, null, this.fields, methods, importer);

        return new SymbolTableBuilderResult(symbolTable, reports);
    }

    private List<MethodSymbol> buildMethods(JmmNode classDecl) {

        return classDecl.getChildren(METHOD_DECL).stream()
                .map(this::buildMethod)
                .toList();

    }

    private MethodSymbol buildMethod(JmmNode method) {
        var methodName = method.get("name");
        Set<String> seenNames = new HashSet<>();

        JmmType returnType;
        JmmNode returnTypeNode = method.getChildren(METHOD_RETURN_TYPE).getFirst();
        
        // Check if returnTypeNode has children (is a type) or is just VOID
        var typeChildren = returnTypeNode.getChildren(TYPE);
        if (typeChildren.isEmpty()) {
            // It's VOID
            returnType = JmmPrimitiveType.VOID;
        } else {
            // It's a type
            returnType = TypeUtils.convertType(typeChildren.getFirst());
        }

        // Get parameters either directly from METHOD_DECL or from PARAMETER_LIST child
        List<JmmNode> paramNodes;
        var paramListChildren = method.getChildren(PARAMETER_LIST);
        if (!paramListChildren.isEmpty()) {
            // Parameters are in a PARAMETER_LIST child
            paramNodes = paramListChildren.getFirst().getChildren(JmmKind.METHOD_PARAM);
        } else {
            // Parameters are direct children (fallback for older grammar)
            paramNodes = method.getChildren(JmmKind.METHOD_PARAM);
        }
        
        var params = paramNodes.stream()
                .map(param -> {
                    String paramName = param.get("name");
                    if (!seenNames.add(paramName)) {
                        reports.add(newError(param, "Duplicate parameter name: " + paramName));
                    }
                    JmmNode paramTypeNode = param.getChildren(TYPE).getFirst();
                    JmmType paramType = TypeUtils.convertType(paramTypeNode);
                    return new Symbol(paramType, paramName);
                })
                .toList();


        var locals = method.getChildren(VAR_DECL).stream()
                .map(varDecl -> {
                    String varName = varDecl.get("name");
                    if(!seenNames.add(varName)) {
                        reports.add(newError(varDecl, "Duplicate local variable name: " + varName));
                    }
                    JmmNode varTypeNode = varDecl.getChildren(TYPE).getFirst();
                    JmmType varType = TypeUtils.convertType(varTypeNode);
                    return new Symbol(varType, varName);
                })
                .toList();

        var visibility =  Visibility.PUBLIC;
        var isStatic = method.getBoolean(JmmAttributes.METHOD_DECL.IS_STATIC, false);
        return new MethodSymbol(methodName, returnType, params, locals, isStatic, visibility);
    }


}
