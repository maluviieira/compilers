package pt.up.fe.comp2026.ast;

import pt.up.fe.comp.jmm.analysis.table.MethodSymbol;
import pt.up.fe.comp.jmm.analysis.table.Signature;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.reflection.Importer;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmPrimitiveType;
import pt.up.fe.comp.jmm.analysis.table.type.JmmType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmArrayType;
import pt.up.fe.comp.jmm.analysis.table.type.impls.JmmClassType;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.Kind;
import pt.up.fe.comp2026.jmm.ast.JmmKind;
import pt.up.fe.comp2026.symboltable.JmmSymbolTable;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static pt.up.fe.comp2026.jmm.ast.JmmKind.*;


/**
 * Utility methods regarding types.
 */
public class TypeUtils {

    private final String currentClassFqn;
    private final List<String> imports;
    private final Importer importer;
    private MethodSymbol currentMethod;

    public TypeUtils(String currentClassFqn, List<String> imports, Importer importer) {
        this.currentClassFqn = currentClassFqn;
        this.imports = imports;
        this.importer = importer;
        this.currentMethod = null;
    }

    public static TypeUtils with(SymbolTable table) {
        JmmSymbolTable jmmTable = (JmmSymbolTable) table;
        return new TypeUtils(jmmTable.getFullyQualifiedName(), jmmTable.getImports(), jmmTable.getImporter());
    }

    public static JmmPrimitiveType intType() {
        return JmmPrimitiveType.INT;
    }

    public JmmType convertType(JmmNode typeNode) {
        assert (TYPE.check(typeNode));
        Kind kind = typeNode.getKind();

        return switch (kind) {
            case INT_TYPE -> JmmPrimitiveType.INT;
            case BOOLEAN_TYPE -> JmmPrimitiveType.BOOLEAN;
            case VOID_TYPE -> JmmPrimitiveType.VOID;

            case INT_ARRAY_TYPE ->  JmmArrayType.of(JmmPrimitiveType.INT);
            
            case CLASS_TYPE -> {
                String className = typeNode.get("name");
                String fullyQualifiedName = resolveClassNameInternal(className);
                yield JmmClassType.ofInstance(fullyQualifiedName, isImported(className));
            }
            
            case CLASS_ARRAY_TYPE -> {
                String className = typeNode.get("name");
                String fullyQualifiedName = resolveClassNameInternal(className);
                yield JmmArrayType.of(JmmClassType.ofInstance(fullyQualifiedName, isImported(className)));
            }

            default -> throw new RuntimeException("Unknown type kind '" + kind + "' of node '" + typeNode + "'");
        };
    }

    private String resolveClassNameInternal(String simpleName) {
        // Check if it's the current class
        String currentClassName = currentClassFqn.substring(currentClassFqn.lastIndexOf('.') + 1);
        if (currentClassName.equals(simpleName)) {
            return currentClassFqn;
        }
        
        // Check if it's imported
        var importedFqn = getImportedFullyQualifiedName(simpleName);
        if (importedFqn.isPresent()) {
            return importedFqn.get();
        }
        
        // Check if it's an implicit import (like java.lang.*)
        var implicitImport = importer.tryImplicitImport(simpleName);
        if (implicitImport.isPresent()) {
            return implicitImport.get().getFullyQualifiedName();
        }
        
        // If not found, return with just the simple name (will be resolved later or error)
        return simpleName;
    }

    public String resolveClassName(String simpleName) {
        return resolveClassNameInternal(simpleName);
    }

    private Optional<String> getImportedFullyQualifiedName(String simpleName) {
        var dotName = "." + simpleName;
        return imports.stream().filter(i -> i.equals(simpleName) || i.endsWith(dotName)).findFirst();
    }

    private boolean isImported(String simpleName) {
        return getImportedFullyQualifiedName(simpleName).isPresent();
    }


    /**
     * Gets the {@link JmmType} of an arbitrary expression.
     *
     * @param expr
     * @return
     */
    public JmmType getExprType(JmmNode expr) {
        return switch (expr.getKind()) {
            case INTEGER_LITERAL -> intType();
            case BINARY_EXPR -> getBinExprType(expr);
            case VAR_REF_EXPR -> getVarExprType(expr);
            case BOOL_LITERAL -> JmmPrimitiveType.BOOLEAN;
            case ARRAY_ACCESS -> getArrayAccessType(expr);
            case FIELD_ACCESS -> getFieldAccessType(expr);
            case METHOD_CALL_NO_ARGS, METHOD_CALL_SINGLE_ARG, METHOD_CALL_MULTI_ARGS -> getMethodCallType(expr);
            case NOT_EXPR -> JmmPrimitiveType.BOOLEAN;
            case PARENTHESIS -> {
                JmmNode inner = expr.getChild(0);
                yield getExprType(inner);
            }
            default ->
                    throw new UnsupportedOperationException("Can't compute type for expression kind '" + expr.getKind() + "'");
        };
    }


    public Signature getMethodDeclSignature(JmmNode methodDecl) {
        // Ensure given node is a MethodDecl
        METHOD_DECL.check(methodDecl);

        // Get name of the method
        var methodName = methodDecl.get("methodName");

        // Get all parameters and their types
        var paramNodes = methodDecl.getChildren(JmmKind.METHOD_PARAM);
        List<JmmType> params = new ArrayList<>();
        
        for (JmmNode param : paramNodes) {
            var typeNodes = param.getChildren(TYPE);
            if (!typeNodes.isEmpty()) {
                JmmType paramType = convertType(typeNodes.getFirst());
                params.add(paramType);
            }
        }

        // Create method signature with method name and types of parameters
        return new Signature(methodName, params);
    }


    private JmmType getBinExprType(JmmNode binaryExpr) {

        // Get operator
        String operator = binaryExpr.get("op");

        return switch (operator) {
            case "+", "-", "*", "/" -> intType();
            case "<", "<=", ">", ">=", "==", "!=" -> JmmPrimitiveType.BOOLEAN;
            case "&&", "||" -> JmmPrimitiveType.BOOLEAN;
            default ->
                    throw new RuntimeException("Unknown operator '" + operator + "' of expression '" + binaryExpr + "'");
        };
    }

    private JmmType getVarExprType(JmmNode varRefExpr) {
        String varName = varRefExpr.get("name");
        
        // Check if it's a parameter of current method
        if (currentMethod != null) {
            var paramOpt = currentMethod.getParameter(varName);
            if (paramOpt.isPresent()) {
                return paramOpt.get().type();
            }
            
            // Check if it's a local variable of current method
            var localVarOpt = currentMethod.getLocalVariable(varName);
            if (localVarOpt.isPresent()) {
                return localVarOpt.get().type();
            }
        }
        
        // Try to find as field (would need symbol table)
        throw new RuntimeException("Variable not found: " + varName);
    }

    private JmmType getArrayAccessType(JmmNode arrayAccess) {
        JmmNode arrayExpr = arrayAccess.getChild(0);
        JmmType arrayType = getExprType(arrayExpr);
        
        if (arrayType instanceof JmmArrayType) {
            return ((JmmArrayType) arrayType).itemType();
        }
        
        throw new RuntimeException("Cannot access array index on non-array type: " + arrayType);
    }

    private JmmType getFieldAccessType(JmmNode fieldAccess) {
        // For now, return int - needs symbol table for proper implementation
        return intType();
    }

    private JmmType getMethodCallType(JmmNode methodCall) {
        // For now, return int - needs symbol table for proper implementation
        return intType();
    }

    /**
     * Check if two types are compatible (can assign source to target)
     */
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
            // For now, only exact match works
            // TODO: implement inheritance checking
            return targetType.equals(sourceType);
        }
        
        return false;
    }

    /**
     * Check if operands in a binary operation are compatible
     */
    public boolean areBinaryOperandsCompatible(String operator, JmmType leftType, JmmType rightType) {
        return switch (operator) {
            case "+", "-", "*", "/" -> {
                // Arithmetic: both must be int
                yield leftType.equals(intType()) && rightType.equals(intType());
            }
            case "<", "<=", ">", ">=", "==", "!=" -> {
                // Comparison: both must be int (or compatible types)
                yield (leftType.equals(intType()) && rightType.equals(intType())) ||
                      (leftType.equals(JmmPrimitiveType.BOOLEAN) && rightType.equals(JmmPrimitiveType.BOOLEAN));
            }
            case "&&", "||" -> {
                // Logical: both must be boolean
                yield leftType.equals(JmmPrimitiveType.BOOLEAN) && rightType.equals(JmmPrimitiveType.BOOLEAN);
            }
            default -> false;
        };
    }

    public void setCurrentMethod(MethodSymbol currentMethod) {
        this.currentMethod = currentMethod;
    }
}
