package com.cio.createinteroperable.generation;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Generator Balance mixins hook exact spots in Power Grid's and Electro Energetics' own bytecode. A mixin that no
 * longer finds its spot crashes the game when it loads (on a dedicated server too) and no compile can notice, so this
 * reads the upstream classes from the build's own dependencies and fails the build the moment a spot moves, e.g. after
 * a dependency bump. Verified by hand against CEE 8345582 / PG 8648636.
 */
class GeneratorBalanceTargetsTest {
    private static final String CEE_ROTOR = "com/george_vi/electroenergetics/content/rotor/AlternatorRotorBlockEntity";
    private static final String PG_CLUTCH = "org/patryk3211/powergrid/kinetics/generator/clutch/GeneratorClutchBlockEntity";
    private static final String KINETIC = "com/simibubi/create/content/kinetics/base/KineticBlockEntity";
    private static final String CONFIG_FLOAT_GET = "net/createmod/catnip/config/ConfigBase$ConfigFloat.getF()F";

    /** What a class declares, and the calls / field reads inside the methods we care about, in order. */
    private record Model(String superName, List<String> methods, List<String> calls, List<String> fields) {
    }

    private static Model read(String internalName, String method) throws IOException {
        try (InputStream in = GeneratorBalanceTargetsTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, internalName + " is not on the test classpath");
            List<String> methods = new ArrayList<>();
            List<String> calls = new ArrayList<>();
            List<String> fields = new ArrayList<>();
            String[] superName = new String[1];
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public void visit(int version, int access, String name, String sig, String sup, String[] itf) {
                    superName[0] = sup;
                }

                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exc) {
                    methods.add(name + desc);
                    if (!(name + desc).equals(method)) {
                        return null;
                    }
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int op, String owner, String n, String d, boolean itf) {
                            calls.add(owner + "." + n + d);
                        }

                        @Override
                        public void visitFieldInsn(int op, String owner, String n, String d) {
                            fields.add(n);
                        }
                    };
                }
            }, ClassReader.SKIP_FRAMES);
            return new Model(superName[0], methods, calls, fields);
        }
    }

    @Test
    void ceeRotorStressStillReadsTheTwoMultipliersInOrder() throws IOException {
        Model m = read(CEE_ROTOR, "calculateStressApplied()F");
        assertEquals(KINETIC, m.superName(), "CeeRotorBalanceMixin extends KineticBlockEntity: the target must too");
        assertEquals(2, m.calls().stream().filter(CONFIG_FLOAT_GET::equals).count(),
                "the mixin wraps getF() with ordinal 1: there must be exactly two");
        List<String> multipliers = m.fields().stream().filter(f -> f.startsWith("rotor") && f.endsWith("Multiplier")).toList();
        assertEquals(List.of("rotorPowerMultiplier", "rotorStressMultiplier"), multipliers,
                "ordinal 1 must be rotorStressMultiplier");
    }


    @Test
    void pgClutchSourceForceStillCallsTorqueForStressOnce() throws IOException {
        Model m = read(PG_CLUTCH, "sourceForce(F)F");
        assertEquals(1, m.calls().stream().filter((PG_CLUTCH + ".torqueForStress()F")::equals).count(),
                "PgClutchBalanceMixin redirects the one torqueForStress() call in sourceForce");
        assertTrue(m.methods().contains("torqueForStress()F"), "torqueForStress() is declared by the clutch itself");
    }
}
