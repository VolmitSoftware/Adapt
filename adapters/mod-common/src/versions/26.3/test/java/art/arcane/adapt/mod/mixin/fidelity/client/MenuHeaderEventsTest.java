package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.screenfx.MenuHeaderClient;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.Inject;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuHeaderEventsTest {
    private static final String CONTAINER = Type.getInternalName(AbstractContainerScreen.class);
    private static final String RECIPE_BOOK = "net/minecraft/client/gui/screens/inventory/AbstractRecipeBookScreen";
    private static final String EXTRACT = "extractRenderState";

    @Test
    void theHeaderRendersOnceWithTheContainerContentsAndNeverOverTheRecipeBookAlone() throws IOException {
        List<Method> injectors = Arrays.stream(MenuHeaderEvents.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Inject.class)).toList();
        assertEquals(1, injectors.size());
        Method injector = injectors.getFirst();
        Inject hook = injector.getAnnotation(Inject.class);
        assertEquals(1, hook.method().length);
        assertEquals(1, hook.at().length);
        assertEquals("TAIL", hook.at()[0].value());
        assertEquals(1, Arrays.stream(method(Type.getInternalName(MenuHeaderEvents.class), injector.getName()).instructions.toArray())
                .filter(instruction -> instruction instanceof MethodInsnNode call
                        && call.owner.equals(Type.getInternalName(MenuHeaderClient.class)) && call.name.equals("render")).count());

        String target = hook.method()[0];
        MethodNode ordinary = method(CONTAINER, EXTRACT);
        if (ordinary == null) {
            assertEquals("render", target);
            return;
        }
        MethodNode recipeBook = method(RECIPE_BOOK, EXTRACT);
        assertNotNull(recipeBook);
        assertEquals(1, headerCalls(ordinary, target, target.equals(EXTRACT) ? 1 : 0, false, false));
        assertEquals(1, headerCalls(recipeBook, target, 0, false, true));
        assertEquals(1, headerCalls(recipeBook, target, 0, true, false));
        assertEquals(0, headerCalls(recipeBook, target, 0, true, true));
        assertEquals(1, Arrays.stream(method(CONTAINER, target).instructions.toArray())
                .filter(instruction -> instruction.getOpcode() == Opcodes.RETURN).count());
    }

    private static MethodNode method(String owner, String name) throws IOException {
        try (var stream = MenuHeaderEventsTest.class.getResourceAsStream("/" + owner + ".class")) {
            assertNotNull(stream, owner);
            ClassNode type = new ClassNode();
            new ClassReader(stream).accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return type.methods.stream().filter(method -> method.name.equals(name)).findFirst().orElse(null);
        }
    }

    private static int headerCalls(MethodNode render, String target, int calls, boolean bookVisible, boolean narrow) {
        AbstractInsnNode previous = null;
        for (AbstractInsnNode instruction = render.instructions.getFirst(); instruction != null; ) {
            AbstractInsnNode next = instruction.getNext();
            if (instruction instanceof MethodInsnNode call && call.owner.equals(CONTAINER) && call.name.equals(target)) {
                calls++;
            } else if (instruction instanceof JumpInsnNode jump) {
                boolean branch = switch (jump.getOpcode()) {
                    case Opcodes.GOTO -> true;
                    case Opcodes.IFEQ -> !recipeCondition(previous, bookVisible, narrow);
                    default -> throw new AssertionError("Unexpected render branch " + jump.getOpcode());
                };
                if (branch) {
                    assertTrue(render.instructions.indexOf(jump.label) > render.instructions.indexOf(instruction));
                    next = jump.label;
                }
            }
            if (instruction.getOpcode() >= 0) {
                previous = instruction;
            }
            instruction = next;
        }
        return calls;
    }

    private static boolean recipeCondition(AbstractInsnNode previous, boolean bookVisible, boolean narrow) {
        if (previous instanceof MethodInsnNode call && call.name.equals("isVisible")) {
            return bookVisible;
        }
        if (previous instanceof FieldInsnNode field && field.name.equals("widthTooNarrow")) {
            return narrow;
        }
        throw new AssertionError("Unexpected recipe-book render condition");
    }
}
