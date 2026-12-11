package art.arcane.adapt.bukkit.canvas.server;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CanvasMenuTest {
  @BeforeAll
  static void bootstrap() {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
  }

  @Test
  void everySlotRefusesToMoveItems() {
    CanvasMenu menu = new CanvasMenu(1, 3, null, null, null, null);
    assertThat(menu.slots).hasSize(3 * 9 + CanvasMenu.LOWER_SLOTS);
    for (Slot slot : menu.slots) {
      assertThat(slot.mayPickup(null)).isFalse();
      assertThat(slot.mayPlace(ItemStack.EMPTY)).isFalse();
      assertThat(slot.allowModification(null)).isFalse();
    }
  }

  /** Slot's own constructor gained a Section parameter in 26.4; one jar serves 26.1.2 through 26.4. */
  @Test
  void slotsAvoidTheConstructorThatChangedIn264() throws IOException {
    List<String> constructors = new ArrayList<>();
    try (InputStream input = CanvasMenu.class.getResourceAsStream("CanvasMenu.class")) {
      ClassModel model = ClassFile.of().parse(input.readAllBytes());
      for (MethodModel method : model.methods()) {
        method.code().ifPresent(code -> code.elementStream()
            .filter(element -> element instanceof InvokeInstruction)
            .map(element -> (InvokeInstruction) element)
            .filter(invoke -> invoke.name().equalsString("<init>") && invoke.owner().asInternalName().startsWith("net/minecraft/world/inventory/"))
            .forEach(invoke -> constructors.add(invoke.owner().asInternalName() + invoke.type().stringValue())));
      }
    }
    assertThat(constructors).isNotEmpty().doesNotContain("net/minecraft/world/inventory/Slot(Lnet/minecraft/world/Container;III)V");
  }
}
