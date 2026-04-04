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

        // IMPORTS - process first so we can resolve types
        var importNodes = root.getChildren(IMPORT_DECL);
        List<String> importNodesByName = new ArrayList<>();
        
        for (var node : importNodes) {
            List<String> importPathList = node.getObjectAsList("name", String.class);
            String fullImport = String.join(".", importPathList);

            // Skip empty imports
            if (fullImport.isEmpty()) {
                continue;
            }

            // only add if not already present (de-duplicate)
            if (!this.imports.contains(fullImport)) {
                this.imports.add(fullImport);
                importNodesByName.add(fullImport);
            }
            
            // Validate that the import exists
            boolean exists = importer.inClassPath(fullImport);
            boolean isImplicit = importer.isImplicitImport(fullImport);
            if (!exists && !isImplicit) {
                reports.add(newError(node, "Import '" + fullImport + "' not found"));
            }
        }

        // Resolve super class first so we can pass it to TypeUtils
        String superFqn = null;
        if (classDecl.hasAttribute("parentName")) {
            String parentName = classDecl.get("parentName");

            if (parentName.equals(className)) {
                reports.add(newError(classDecl, "Class '" + className + "' cannot extend itself"));
            }
            
            // resolve the parent class name - need a temporary TypeUtils without super info
            TypeUtils tempTypeUtils = new TypeUtils(this.imports, this.importer, fullyQualifiedName);
            superFqn = tempTypeUtils.resolveClassName(parentName);
            
            // check if the super class can be resolved
            if (superFqn.equals(parentName) && !parentName.equals(className)) {
                // the class name was not resolved to a fully qualified name
                // check if it's an implicit import
                if (!importer.isImplicitImport(parentName) && !importer.inClassPath(parentName)) {
                    reports.add(newError(classDecl, "Super class '" + parentName + "' not found"));
                }
            }
        }

        // Create TypeUtils with imports
        TypeUtils typeUtils = new TypeUtils(this.imports, this.importer, fullyQualifiedName);

        // FIELDS - process after imports so we can resolve type names
        // 1. get all var_decl children of the class declaration (can be direct children or inside classBody nodes)
        var fieldNodes = new ArrayList<>(classDecl.getChildren(VAR_DECL));
        // also get VAR_DECL nodes from classBody children
        for (var classBodyNode : classDecl.getChildren(JmmKind.CLASS_BODY)) {
            fieldNodes.addAll(classBodyNode.getChildren(VAR_DECL));
        }

        // 2. map those nodes to symbol objects
        for (var node : fieldNodes) {
            String name = node.get("name");
            JmmNode typeNode = node.getChild(0);
            JmmType type = typeUtils.convertType(typeNode);

            // Check if field type is void
            if (type.equals(JmmPrimitiveType.VOID)) {
                reports.add(newError(node, "Field '" + name + "' cannot have void type"));
            }

            this.fields.add(new Symbol(type, name));
        }

        var methods = buildMethods(classDecl, typeUtils);

        var symbolTable = new JmmSymbolTable(this.imports, fullyQualifiedName, superFqn, this.fields, methods, importer);

        return new SymbolTableBuilderResult(symbolTable, reports);
    }

    private List<MethodSymbol> buildMethods(JmmNode classDecl, TypeUtils typeUtils) {
        var methodNodes = new ArrayList<>(classDecl.getChildren(METHOD_DECL));
        
        // also get METHOD_DECL nodes from classBody children
        for (var classBodyNode : classDecl.getChildren(JmmKind.CLASS_BODY)) {
            methodNodes.addAll(classBodyNode.getChildren(METHOD_DECL));
        }
        
        return methodNodes.stream()
                .map(m -> buildMethod(m, typeUtils))
                .toList();

    }

    private MethodSymbol buildMethod(JmmNode method, TypeUtils typeUtils) {
        var methodName = method.get("methodName");
        Set<String> seenNames = new HashSet<>();

        JmmType returnType;
        JmmNode returnTypeNode = method.getChildren(METHOD_RETURN_TYPE).getFirst();
        
        // check if returnTypeNode has children (is a type) or is just void
        var typeChildren = returnTypeNode.getChildren(TYPE);
        if (typeChildren.isEmpty()) {
            returnType = JmmPrimitiveType.VOID;
        } else {
            returnType = typeUtils.convertType(typeChildren.getFirst());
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
                    JmmType paramType = typeUtils.convertType(paramTypeNode);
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
                    JmmType varType = typeUtils.convertType(varTypeNode);
                    
                    // Check if local variable type is void
                    if (varType.equals(JmmPrimitiveType.VOID)) {
                        reports.add(newError(varDecl, "Local variable '" + varName + "' cannot have void type"));
                    }
                    
                    return new Symbol(varType, varName);
                })
                .toList();

        // Determine visibility
        var visibility = Visibility.PACKAGE_PROTECTED;
        if (method.hasAttribute("visibility") && method.get("visibility") != null) {
            var visibilityKeyword = method.get("visibility");
            visibility = switch (visibilityKeyword) {
                case "public" -> Visibility.PUBLIC;
                case "private" -> Visibility.PRIVATE;
                case "protected" -> Visibility.PROTECTED;
                default -> Visibility.PACKAGE_PROTECTED;
            };
        }
        
        var isStatic = method.getBoolean(JmmAttributes.METHOD_DECL.IS_STATIC, false);
        return new MethodSymbol(methodName, returnType, params, locals, isStatic, visibility);
    }


}
