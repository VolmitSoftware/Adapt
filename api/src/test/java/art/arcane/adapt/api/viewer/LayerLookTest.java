package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LayerLookTest {
  private static final Id FILIGREE = Id.adapt("fx/golem_filigree");

  @Test
  void anInsetCarriesItsOwnTextureOnTheChestFace() {
    LayerLook inset = LayerLook.inset(LayerLook.Anchor.CHEST, FILIGREE, 0xFFFFFFFF);

    assertThat(inset.kind()).isEqualTo(LayerLook.Kind.INSET);
    assertThat(inset.anchor()).isEqualTo(LayerLook.Anchor.CHEST);
    assertThat(inset.block()).isEqualTo(FILIGREE);
    assertThat(inset.color()).isEqualTo(0xFFFFFFFF);
    assertThat(inset.counted()).isFalse();
  }

  @Test
  void anInsetSitsOnlyOnABodyFace() {
    assertThat(LayerLook.inset(LayerLook.Anchor.BODY, FILIGREE, 0xFFFFFFFF).anchor()).isEqualTo(LayerLook.Anchor.BODY);
    assertThat(LayerLook.inset(LayerLook.Anchor.BACK, FILIGREE, 0xFFFFFFFF).anchor()).isEqualTo(LayerLook.Anchor.BACK);
    assertThatThrownBy(() -> LayerLook.inset(LayerLook.Anchor.HEAD, FILIGREE, 0xFFFFFFFF))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> LayerLook.inset(LayerLook.Anchor.ABOVE, FILIGREE, 0xFFFFFFFF))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anItemLookCanNameItsOwnItem() {
    LayerLook barbs = LayerLook.item(LayerLook.Anchor.BACK, Id.minecraft("arrow")).withCount();

    assertThat(barbs.kind()).isEqualTo(LayerLook.Kind.ITEM);
    assertThat(barbs.block()).isEqualTo(Id.minecraft("arrow"));
    assertThat(barbs.counted()).isTrue();
    assertThat(LayerLook.item(LayerLook.Anchor.BACK).block()).isNull();
  }

  @Test
  void noLookIsTheCreeperSwirlOrABreakStageDecal() {
    List<String> kinds = Arrays.stream(LayerLook.Kind.values()).map(Enum::name).toList();

    assertThat(kinds).containsExactly("NONE", "ITEM", "TINT", "PIPS", "COAT", "INSET", "SKIN");
  }

  @Test
  void aSkinLookNamesItsTexturePairAndSitsOnTheBody() {
    LayerLook wraps = LayerLook.skin(Id.adapt("fx/crafting/hand_wrap"));

    assertThat(wraps.kind()).isEqualTo(LayerLook.Kind.SKIN);
    assertThat(wraps.block()).isEqualTo(Id.adapt("fx/crafting/hand_wrap"));
    assertThat(wraps.anchor()).isEqualTo(LayerLook.Anchor.BODY);
  }

  @Test
  void theArmourCrackIsAFlushCrackOnTheChest() {
    assertThat(LayerLook.ARMOR_CRACK.kind()).isEqualTo(LayerLook.Kind.INSET);
    assertThat(LayerLook.ARMOR_CRACK.anchor()).isEqualTo(LayerLook.Anchor.CHEST);
    assertThat(LayerLook.ARMOR_CRACK.block()).isEqualTo(Id.minecraft("block/destroy_stage_6"));
  }
}
