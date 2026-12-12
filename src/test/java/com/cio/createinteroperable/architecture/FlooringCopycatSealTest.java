package com.cio.createinteroperable.architecture;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CIO's copycats (Flooring Copycat, Copycat Encased Pipe, Embedded Valve) must stop
 * light like full blocks whatever they copy (user rules, 2026-12-04 and 2026-12-05), and
 * the Flooring Copycat stops air too. They are registered {@code noOcclusion} so their
 * neighbours never cull faces against them (no x-ray), which on its own would let light
 * through (light block 1); these checks keep the overrides that undo that, and the
 * climate room scan's wall rule.
 */
class FlooringCopycatSealTest {
    /** Every CIO copycat block: each stops light like a full block (user rule, 2026-12-05). */
    private static final List<String> BLOCKS = List.of(
            "com/cio/createinteroperable/copycat/FlooringCopycatBlock.class",
            "com/cio/createinteroperable/copycat/CopycatEncasedPipeBlock.class",
            "com/cio/createinteroperable/copycat/EmbeddedFluidValveBlock.class");

    @Test
    void stopsLightCompletely() throws IOException {
        for (String block : BLOCKS) {
            ClassNode node = blockClass(block);
            MethodNode lightBlock = method(node, "getLightBlock");
            assertNotNull(lightBlock, block + " must override getLightBlock (noOcclusion would let light through)");
            assertEquals(List.of(Opcodes.BIPUSH + ":15", Opcodes.IRETURN + ""), code(lightBlock),
                    block + ": getLightBlock must return 15");
            MethodNode skylight = method(node, "propagatesSkylightDown");
            assertNotNull(skylight, block + " must override propagatesSkylightDown");
            assertEquals(List.of(Opcodes.ICONST_0 + "", Opcodes.IRETURN + ""), code(skylight),
                    block + ": propagatesSkylightDown must return false");
        }
    }

    @Test
    void isAClimateWall() throws IOException {
        Path tag = Path.of(System.getProperty("cio.resources"))
                .resolve("data/createinteroperable/tags/block/climate_barrier.json");
        assertTrue(Files.readString(tag).contains("\"createinteroperable:flooring_copycat\""),
                "flooring_copycat must be in #createinteroperable:climate_barrier so rooms never leak through it");
    }

    private static ClassNode blockClass(String block) throws IOException {
        for (String dir : System.getProperty("cio.classes").split(File.pathSeparator)) {
            Path file = Path.of(dir).resolve(block);
            if (Files.exists(file)) {
                ClassNode node = new ClassNode();
                new ClassReader(Files.readAllBytes(file)).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                return node;
            }
        }
        throw new AssertionError("compiled " + block + " not found");
    }

    private static MethodNode method(ClassNode node, String name) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name)) {
                return method;
            }
        }
        return null;
    }

    /** The method's real instructions, as "opcode" or "opcode:operand". */
    private static List<String> code(MethodNode method) {
        List<String> out = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() < 0) {
                continue;
            }
            out.add(insn instanceof IntInsnNode i ? insn.getOpcode() + ":" + i.operand : insn.getOpcode() + "");
        }
        return out;
    }
}
