package pt.up.fe.comp.cp1.extensions.semantics.arrays;

import org.junit.Test;

/**
 * Test that void cannot be used as base type for fields and local variables.
 */
public class VoidTypeSemanticAnalysisTest extends pt.up.fe.comp.test.env.JmmTestEnv {
    private static final String BASE_PATH = "pt/up/fe/comp/cp1/extensions/semantics/arrays/semanticanalysis/";
    private static final String RESOURCES_LOCATION = "test-public";

    public VoidTypeSemanticAnalysisTest() {
        super(BASE_PATH, RESOURCES_LOCATION);
    }

    @Test
    public void voidCannotBeFieldType() {
        setDescription("Field cannot have void type");
        semantics("VoidFieldFail.jmm", true);
        semantics("VoidFieldOk.jmm", false);
    }

    @Test
    public void voidCannotBeLocalVarType() {
        setDescription("Local variable cannot have void type");
        semantics("VoidLocalVarFail.jmm", true);
        semantics("VoidLocalVarOk.jmm", false);
    }
}
