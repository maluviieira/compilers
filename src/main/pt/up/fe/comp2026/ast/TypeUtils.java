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

    public TypeUtils(String currentClassFqn, List<String> imports, Importer importer) {
        this.currentClassFqn = currentClassFqn;
        this.imports = imports;
        this.importer = importer;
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
            default ->
                    throw new UnsupportedOperationException("Can't compute type for expression kind '" + expr.getKind() + "'");
        };
    }


    public Signature getMethodDeclSignature(JmmNode methodDecl) {
        // Ensure given node is a MethodDecl
        METHOD_DECL.check(methodDecl);

        // Get name of the method
        var methodName = methodDecl.get("name");

        System.out.println("[TODO] TypeUtils.getMethodDeclSignature(): Supporting only methods with a single parameter that is an int, needs to be expanded");
        var params = List.of(intType());

        // Create method signature with method name and types of parameters
        return new Signature(methodName, params);
    }


    private JmmType getBinExprType(JmmNode binaryExpr) {

        // Get operator
        String operator = binaryExpr.get("op");

        return switch (operator) {
            case "+", "*" -> intType();
            default ->
                    throw new RuntimeException("Unknown operator '" + operator + "' of expression '" + binaryExpr + "'");
        };
    }

    private JmmType getVarExprType(JmmNode varRefExpr) {
        System.out.println("[TODO] TypeUtils.getVarExprType(): Implement type inference for VarExpr. You will need to determine in which method the VarRef is and use the symbol table");
        return intType();
    }



}
