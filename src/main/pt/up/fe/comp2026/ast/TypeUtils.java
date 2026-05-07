package pt.up.fe.comp2026.ast;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.Signature;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2026.jmm.ast.JmmKind;
import pt.up.fe.comp2026.symboltable.JmmSymbolTable;
import pt.up.fe.specs.util.SpecsCheck;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;


public class TypeUtils {


    private final JmmSymbolTable table;
    private final List<String> imports;
    private final pt.up.fe.comp.jmm.analysis.table.reflection.Importer importer;
    private final String className;

    public TypeUtils(SymbolTable table) {
        this.table = (JmmSymbolTable) table;
        this.imports = table.getImports();
        this.importer = ((JmmSymbolTable) table).getImporter();
        this.className = table.getFullyQualifiedName();
    }

    public TypeUtils(List<String> imports, pt.up.fe.comp.jmm.analysis.table.reflection.Importer importer) {
        this.table = null;
        this.imports = imports;
        this.importer = importer;
        this.className = null;
    }

    public TypeUtils(List<String> imports, pt.up.fe.comp.jmm.analysis.table.reflection.Importer importer, String className) {
        this.table = null;
        this.imports = imports;
        this.importer = importer;
        this.className = className;
    }

    public static TypeUtils with(SymbolTable table) {
        return new TypeUtils(table);
    }

    public static JmmPrimitiveType intType() {
        return JmmPrimitiveType.INT;
    }

    public static JmmPrimitiveType boolType() {
        return JmmPrimitiveType.BOOLEAN;
    }

    public JmmType convertType(JmmNode typeNode) {
        if (typeNode == null) {
            return intType();
        }

        if (INT_ARRAY_TYPE.check(typeNode)) {
            List<String> brackets = new ArrayList<>();
            if (typeNode.hasAttribute("brackets")) {
                brackets = typeNode.getObjectAsList("brackets", String.class);
            }
            int dims = brackets.isEmpty() ? 1 : brackets.size();
            return new JmmArrayType(JmmPrimitiveType.INT, dims);
        }

        if (BOOLEAN_TYPE.check(typeNode)) {
            return JmmPrimitiveType.BOOLEAN;
        }

        if (INT_TYPE.check(typeNode)) {
            return JmmPrimitiveType.INT;
        }

        if (VOID_TYPE.check(typeNode)) {
            return JmmPrimitiveType.VOID;
        }

        if (CLASS_TYPE.check(typeNode)) {
            var typeName = typeNode.get("name");
            var fqn = resolveClassName(typeName);
            boolean isImported = isImportedClass(typeName, fqn);
            return new JmmClassType(fqn, isImported, false);
        }

        if (CLASS_ARRAY_TYPE.check(typeNode)) {
            List<String> brackets = new ArrayList<>();
            if (typeNode.hasAttribute("brackets")) {
                brackets = typeNode.getObjectAsList("brackets", String.class);
            }
            int dims = brackets.isEmpty() ? 1 : brackets.size();
            var typeName = typeNode.get("name");
            var fqn = resolveClassName(typeName);
            boolean isImported = isImportedClass(typeName, fqn);
            return new JmmArrayType(new JmmClassType(fqn, isImported, false), dims);
        }

        return JmmPrimitiveType.INT;
    }

    public JmmType getExprType(JmmNode expr) {
        return getExprType(expr, null);
    }

    public JmmType getExprType(JmmNode expr, JmmNode currentMethod) {
        return switch (expr.getKind()) {
            case INTEGER_LITERAL -> intType();
            case BOOL_LITERAL -> boolType();
            case BINARY_EXPR -> getBinExprType(expr);
            case RELATIONAL_EXPR, EQUALITY_EXPR -> boolType();
            case LOGICAL_AND_EXPR, LOGICAL_OR_EXPR -> boolType();
            case VAR_REF_EXPR -> {
                var type = getVarExprType(expr, currentMethod);
                if (type == null) {
                    throw new RuntimeException("Variable '" + expr.get("name") + "' not found in symbol table");
                }
                yield type;
            }
            case THIS_EXPR -> {
                var className = table != null ? table.getFullyQualifiedName() : null;
                if (className == null) {
                    className = table.getClassName();
                }
                yield new JmmClassType(className, false, false);
            }
            case NEW_OBJECT, NEW_OBJECT_WITH_SINGLE_ARG, NEW_OBJECT_WITH_ARGS -> getNewObjectType(expr);
            case NEW_INT_ARRAY, NEW_INT_ARRAY_EMPTY, NEW_INT_ARRAY_WITH_INIT -> getNewArrayType(expr);
            case METHOD_CALL_NO_ARGS, METHOD_CALL_SINGLE_ARG, METHOD_CALL_MULTI_ARGS, IMPLICIT_METHOD_CALL_NO_ARGS, IMPLICIT_METHOD_CALL_SINGLE_ARG, IMPLICIT_METHOD_CALL -> getMethodCallType(expr);
            case ARRAY_LENGTH -> intType();
            case ARRAY_ACCESS -> intType();
            case FIELD_ACCESS -> getFieldAccessType(expr);
            case STRING_LITERAL -> new JmmClassType("String", false, false);
            case NOT_EXPR -> boolType();
            case UNARY_PLUS_EXPR, UNARY_MINUS_EXPR, PRE_INCREMENT_EXPR, PRE_DECREMENT_EXPR -> intType();
            case PARENTHESIS -> {
                var children = expr.getChildren();
                if (!children.isEmpty()) {
                    yield getExprType(children.get(0), currentMethod);
                }
                yield intType();
            }
            default -> throw new UnsupportedOperationException("Can't compute type for expression kind '" + expr.getKind() + "'");
        };
    }

    private JmmType getBinExprType(JmmNode binaryExpr) {
        String operator = binaryExpr.get("op");

        return switch (operator) {
            case "+", "-", "*", "/", "%" -> intType();
            case "&&", "||" -> boolType();
            case "<", ">", "<=", ">=" -> boolType();
            case "==", "!=" -> boolType();
            default -> throw new RuntimeException("Unknown operator '" + operator + "' of expression '" + binaryExpr + "'");
        };
    }

    private JmmType getVarExprType(JmmNode varRefExpr, JmmNode currentMethod) {
        var varName = varRefExpr.get("name");
        
        if (currentMethod != null) {
            var methodName = currentMethod.get("methodName");
            var methodSymbol = table.getMethods(methodName).stream()
                .filter(m -> m.parameters().stream().anyMatch(p -> p.name().equals(varName)) ||
                             m.getLocalVariable(varName).isPresent())
                .findFirst()
                .orElse(null);
            
            if (methodSymbol != null) {
                var param = methodSymbol.parameters().stream()
                    .filter(p -> p.name().equals(varName))
                    .findFirst();
                if (param.isPresent()) {
                    return param.get().type();
                }
                
                var local = methodSymbol.getLocalVariable(varName);
                if (local.isPresent()) {
                    return local.get().type();
                }
            }
        }
        
        for (var method : table.getMethods()) {
            var param = method.parameters().stream()
                .filter(p -> p.name().equals(varName))
                .findFirst();
            if (param.isPresent()) {
                return param.get().type();
            }
            
            var local = method.getLocalVariable(varName);
            if (local.isPresent()) {
                return local.get().type();
            }
        }
        
        var field = table.getField(varName);
        if (field.isPresent()) {
            return field.get().type();
        }
        
        return null;
    }

    private JmmType getNewObjectType(JmmNode newObject) {
        var className = newObject.get("name");
        var fqn = resolveClassName(className);
        var isImported = !fqn.equals(className);
        return new JmmClassType(fqn, isImported, false);
    }

    private JmmType getNewArrayType(JmmNode newArray) {
        return new JmmArrayType(JmmPrimitiveType.INT, 1);
    }

    private JmmType getFieldAccessType(JmmNode fieldAccess) {
        var fieldName = fieldAccess.get("name");
        if (table != null) {
            var field = table.getField(fieldName);
            if (field.isPresent()) {
                return field.get().type();
            }
        }
        return intType();
    }

    private JmmType getMethodCallType(JmmNode methodCall) {
        var methodNameOpt = methodCall.getOptional("methodName");
        String methodName = methodNameOpt.isPresent() ? methodNameOpt.get() : methodCall.get("name");
        
        var args = getMethodCallArgs(methodCall);
        var paramTypes = args.stream().map(this::getExprType).toList();
        
        var method = findMethod(methodName, paramTypes);
        if (method.isPresent()) {
            return method.get().returnType();
        }
        
        // Try static call: check if className attribute is set
        if (methodCall.hasAttribute("className")) {
            var className = methodCall.getObject("className", String.class);
            var resolved = resolveClassName(className);
            var importedTable = findImportedTable(resolved);
            if (importedTable != null) {
                var methods = importedTable.getMethods(methodName);
                for (var m : methods) {
                    if (paramsMatch(m, paramTypes)) {
                        return m.returnType();
                    }
                }
            }
        }
        
        // Try receiver-based lookup: for obj.method(), look up in receiver's class table
        boolean hasReceiver = JmmKind.check(methodCall, METHOD_CALL_NO_ARGS, METHOD_CALL_SINGLE_ARG, METHOD_CALL_MULTI_ARGS);
        if (hasReceiver && methodCall.getNumChildren() > 0) {
            var receiver = methodCall.getChild(0);
            JmmType receiverType = null;
            try {
                receiverType = getExprType(receiver);
            } catch (Exception e) {
                // Receiver type resolution failed
            }
            if (receiverType instanceof JmmClassType classType) {
                var methodFromClass = findMethodInImportedClass(classType.fullyQualifiedName(), methodName, paramTypes);
                if (methodFromClass.isPresent()) {
                    return methodFromClass.get().returnType();
                }
            }
        }
        
        throw new RuntimeException("Method '" + methodName + "' not found");
    }
    
    private SymbolTable findImportedTable(String className) {
        if (table == null) return null;
        var tableOpt = table.getImportedSymbolTable(className);
        if (tableOpt.isPresent()) return tableOpt.get();
        var simpleName = className.contains(".") ? className.substring(className.lastIndexOf(".") + 1) : className;
        if (!simpleName.equals(className)) {
            tableOpt = table.getImportedSymbolTable(simpleName);
            if (tableOpt.isPresent()) return tableOpt.get();
        }
        return null;
    }
    
    private Optional<MethodSymbol> findMethodInImportedClass(String classFqn, String methodName, List<JmmType> paramTypes) {
        var importedTable = findImportedTable(classFqn);
        if (importedTable == null) return Optional.empty();
        var methods = importedTable.getMethods(methodName);
        for (var m : methods) {
            if (paramsMatch(m, paramTypes)) {
                return Optional.of(m);
            }
        }
        return Optional.empty();
    }
    
    private boolean paramsMatch(MethodSymbol method, List<JmmType> paramTypes) {
        if (method.parameters().size() != paramTypes.size()) return false;
        for (int i = 0; i < paramTypes.size(); i++) {
            var paramType = method.parameters().get(i).type();
            var argType = paramTypes.get(i);
            if (!areTypesCompatible(paramType, argType)) return false;
        }
        return true;
    }

    private Optional<MethodSymbol> findMethod(String name, List<JmmType> paramTypes) {
        var signature = new Signature(name, paramTypes);
        var method = table.getMethod(signature);
        if (method.isPresent()) {
            return method;
        }
        
        var methodsWithName = table.getMethods(name);
        for (var m : methodsWithName) {
            if (paramsMatch(m, paramTypes)) {
                return Optional.of(m);
            }
        }
        
        return findMethodInParent(name, paramTypes);
    }

    private Optional<MethodSymbol> findMethodInParent(String name, List<JmmType> paramTypes) {
        var superName = table.getSuperFullyQualifiedName();
        if (superName == null) {
            return Optional.empty();
        }
        
        var parentTable = table.getImportedSymbolTable(superName);
        if (parentTable.isEmpty()) {
            return Optional.empty();
        }
        
        var methods = parentTable.get().getMethods(name);
        for (var m : methods) {
            if (paramsMatch(m, paramTypes)) {
                return Optional.of(m);
            }
        }
        
        return Optional.empty();
    }

    public List<JmmNode> getMethodCallArgs(JmmNode methodCall) {
        var args = new ArrayList<JmmNode>();
        var children = methodCall.getChildren();
        int startIndex;
        
        if (JmmKind.check(methodCall, METHOD_CALL_NO_ARGS, METHOD_CALL_SINGLE_ARG, METHOD_CALL_MULTI_ARGS)) {
            startIndex = 1;
        } else {
            startIndex = 0;
        }
        
        for (int i = startIndex; i < children.size(); i++) {
            var child = children.get(i);
            if (JmmKind.EXPR.check(child) || isExprKind(child.getKind())) {
                args.add(child);
            }
        }
        return args;
    }

    private boolean isExprKind(pt.up.fe.comp.jmm.ast.Kind kind) {
        var parent = kind.extend();
        return parent.isPresent() && parent.get().toString().equals("Expr");
    }

    public Signature getMethodDeclSignature(JmmNode methodDecl) {
        var methodName = methodDecl.get("methodName");
        var params = new ArrayList<JmmType>();
        
        // Get parameters either directly from METHOD_DECL or from PARAMETER_LIST child
        List<JmmNode> paramNodes;
        var paramListChildren = methodDecl.getChildren(PARAMETER_LIST);
        if (!paramListChildren.isEmpty()) {
            // Parameters are in a PARAMETER_LIST child
            paramNodes = paramListChildren.getFirst().getChildren(METHOD_PARAM);
        } else {
            // Parameters are direct children (fallback for older grammar)
            paramNodes = methodDecl.getChildren(METHOD_PARAM);
        }
        
        for (var paramNode : paramNodes) {
            var typeNode = paramNode.getObject("typeNode", JmmNode.class);
            if (typeNode == null) {
                // Fallback: try to get first TYPE child
                var typeChildren = paramNode.getChildren(TYPE);
                if (!typeChildren.isEmpty()) {
                    typeNode = typeChildren.get(0);
                }
            }
            if (typeNode != null) {
                params.add(convertType(typeNode));
            }
        }
        
        return new Signature(methodName, params);
    }

    public String resolveClassName(String className) {
        return resolveClassName(className, false);
    }

    public String resolveClassName(String className, boolean isImported) {
        if (this.className != null) {
            String simpleName = this.className.contains(".") 
                ? this.className.substring(this.className.lastIndexOf(".") + 1)
                : this.className;
            if (className.equals(simpleName)) {
                return this.className;
            }
        }
        if (table != null && className.equals(table.getClassName())) {
            return table.getFullyQualifiedName();
        }
        if (imports != null) {
            for (var imp : imports) {
                if (imp.endsWith("." + className)) {
                    return imp;
                }
            }
        }
        if (table != null) {
            for (var imp : table.getImports()) {
                if (imp.endsWith("." + className)) {
                    return imp;
                }
            }
        }
        if (importer != null) {
            if (importer.isImplicitImport(className)) {
                // Return fully qualified name for implicit imports (java.lang classes)
                return "java.lang." + className;
            }
        }
        return className;
    }

    private boolean isImportedClass(String simpleName, String fqn) {
        if (fqn.equals(simpleName)) {
            return false;
        }
        if (imports != null) {
            for (var imp : imports) {
                if (imp.endsWith("." + simpleName) || imp.equals(fqn)) {
                    return true;
                }
            }
        }
        if (table != null) {
            for (var imp : table.getImports()) {
                if (imp.endsWith("." + simpleName) || imp.equals(fqn)) {
                    return true;
                }
            }
        }
        // Check if it's a java.lang class (implicitly imported)
        if (fqn.startsWith("java.lang.")) {
            return true;
        }
        return false;
    }

    public boolean areTypesCompatible(JmmType targetType, JmmType sourceType) {
        // Same type
        if (targetType.equals(sourceType)) {
            return true;
        }
        
        // Both are arrays - check element types
        if (targetType instanceof JmmArrayType && sourceType instanceof JmmArrayType) {
            JmmType targetElem = ((JmmArrayType) targetType).itemType();
            JmmType sourceElem = ((JmmArrayType) sourceType).itemType();
            return areTypesCompatible(targetElem, sourceElem);
        }
        
        // Class type compatibility (subclassing)
        if (targetType instanceof JmmClassType && sourceType instanceof JmmClassType) {
            JmmClassType targetClass = (JmmClassType) targetType;
            JmmClassType sourceClass = (JmmClassType) sourceType;
            
            // Check if source is subtype of target
            String sourceName = sourceClass.fullyQualifiedName();
            String targetName = targetClass.fullyQualifiedName();
            
            // Same class
            if (sourceName.equals(targetName)) {
                return true;
            }
            
            // Check if source is the current class
            if (className != null && sourceName.equals(className) && table != null && table.getSuperFullyQualifiedName() != null) {
                // Check if target is the current class's superclass
                String superName = table.getSuperFullyQualifiedName();
                if (superName != null && isSubtypeOf(superName, targetName)) {
                    return true;
                }
            }
            
            // Check via the symbol table's superclass chain
            if (table != null) {
                var current = sourceName;
                while (current != null) {
                    if (current.equals(targetName)) {
                        return true;
                    }
                    var tableOpt = table.getImportedSymbolTable(current);
                    if (tableOpt.isEmpty()) break;
                    var tbl = tableOpt.get();
                    if (!(tbl instanceof JmmSymbolTable jmmTbl)) break;
                    var superFqn = jmmTbl.getSuperFullyQualifiedName();
                    if (superFqn == null) {
                        current = "java.lang.Object";
                    } else {
                        current = superFqn;
                    }
                }
                if ("java.lang.Object".equals(targetName)) {
                    return true;
                }
            }
            
            // Try using reflection for Java standard library classes
            try {
                Class<?> sourceClazz = Class.forName(sourceName);
                Class<?> targetClazz = Class.forName(targetName);
                return targetClazz.isAssignableFrom(sourceClazz);
            } catch (ClassNotFoundException e) {
                // One or both classes not found via reflection
                return false;
            }
        }
        
        return false;
    }

    private boolean isSubtypeOf(String sourceType, String targetType) {
        if (sourceType.equals(targetType)) {
            return true;
        }
        
        if (table == null) {
            return false;
        }
        
        // Try reflection approach for built-in types
        try {
            Class<?> sourceClazz = Class.forName(sourceType);
            Class<?> targetClazz = Class.forName(targetType);
            return targetClazz.isAssignableFrom(sourceClazz);
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

}
