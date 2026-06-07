package pt.up.fe.comp2026.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.type.*;
import pt.up.fe.comp.jmm.analysis.table.reflection.Importer;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.HashMap;
import java.util.Map;

public class JasminUtils {

    private final OllirResult ollirResult;

    private final Map<String, String> fullClassnames;

    private final Importer importer;

    public JasminUtils(OllirResult ollirResult) {
        this.ollirResult = ollirResult;
        this.importer = Importer.fromThisClassPath();
        // Build imports table
        fullClassnames = new HashMap<>();

        // Predefined classnames
        var ownFullyQualified = ollirResult.getOllirClass().getClassFullyQualifiedName().replace('.', '/');
        fullClassnames.put("this", ownFullyQualified);
        fullClassnames.put(ollirResult.getOllirClass().getClassName(), ownFullyQualified);
        // This will be get caught as STRING OLLIR element type.
        // And classes cannot be named String, since it is an OLLIR reserved keyword
        //imports.put("String", "java/lang/String");

        for (var fullImport : ollirResult.getOllirClass().getImports()) {
            var splitted = fullImport.split("\\.");

            // Last element will be the key
            var key = splitted[splitted.length - 1];
            fullClassnames.put(key, fullImport.replace('.', '/'));
        }
    }


    public String getFullClassName(String simpleClassName) {
        if (simpleClassName == null || simpleClassName.isEmpty()) {
            return "java/lang/Object";
        }
        
        // Check if it's in the imports table
        if (fullClassnames.containsKey(simpleClassName)) {
            return fullClassnames.get(simpleClassName);
        }
        
        // Try to load it from classpath
        try {
            Class<?> cls = Class.forName(simpleClassName);
            return cls.getName().replace('.', '/');
        } catch (Exception e) {
            try {
                Class<?> cls = Class.forName("java.lang." + simpleClassName);
                return cls.getName().replace('.', '/');
            } catch (Exception e2) {
                // Default to java/lang/Object if not found
                return "java/lang/Object";
            }
        }
    }

    public String getTypePrefix(Type type) {
        
        if (type instanceof ArrayType) {
            // Array references use 'a' (aload, astore)
            return "a";
        }
        
        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32 -> "i";
                case BOOLEAN -> "i";  // Booleans use int instructions in JVM
                case STRING -> "a";  // String is a reference type
                default -> "i";  // Default to int
            };
        }
        
        // Object/reference types use 'a'
        return "a";
    }

    public String getTypeDescriptor(Type type) {

        if (type instanceof ArrayType arrayType) {
            // For arrays, prepend "[" to the element type descriptor
            var elementDescriptor = getTypeDescriptor(arrayType.getElementType());
            return "[" + elementDescriptor;
        }

        if (type instanceof BuiltinType builtinType) {
            return switch (builtinType.getKind()) {
                case INT32 -> "I";
                case BOOLEAN -> "Z";
                case VOID -> "V";
                case STRING -> "Ljava/lang/String;";
                default ->
                        throw new RuntimeException("Not implemented for element type '" + builtinType.getKind() + "'");
            };
        }

        // Handle object/reference types
        if (type instanceof ClassType classType) {
            var className = classType.getName();
            var fullClassName = getFullClassName(className);
            return "L" + fullClassName + ";";
        }

        throw new RuntimeException("Not implemented for element type '" + type + "'");
    }


    public String getModifier(AccessModifier accessModifier) {
        if (accessModifier == AccessModifier.DEFAULT) {
            return "";
        }
        return accessModifier.name().toLowerCase() + " ";
    }

    public String getLoad(Descriptor reg) {
        var prefix = getTypePrefix(reg.getVarType());
        var value = reg.getVirtualReg();

        if (value >= 0 && value <= 3) {
            return prefix + "load_" + value;
        }
        return prefix + "load " + value;
    }

    public String getStore(Descriptor reg) {
        var prefix = getTypePrefix(reg.getVarType());
        var value = reg.getVirtualReg();

        if (value >= 0 && value <= 3) {
            return prefix + "store_" + value;
        }
        return prefix + "store " + value;
    }



}
