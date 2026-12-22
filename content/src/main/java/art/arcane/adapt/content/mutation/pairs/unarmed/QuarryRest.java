package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Unarmed leading Pickaxe, third ability: Meditating underground slowly repairs the pickaxes on your hotbar. */
public final class QuarryRest extends MeditationAbility<QuarryRest.Config> {
  private static final int HOTBAR = 9;

  public QuarryRest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().repairByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    Loc eye = player.eyeLocation();
    if (player.world().highestBlockY(eye.blockX(), eye.blockZ()) <= eye.blockY()) {
      return false;
    }
    PlayerInventoryRef inventory = player.inventory();
    int repair = byLevel(getConfig().repairByLevel, level);
    boolean repaired = false;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && ItemKinds.isPickaxe(item) && item.damage() > 0) {
        item.setDamage(Math.max(0, item.damage() - repair));
        inventory.setItem(slot, item);
        repaired = true;
      }
    }
    if (repaired) {
      cue(player.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("quarry_dust")), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.WAX_ON, 2, 0.2D, 0.2D, 0.2D, 0.02D, 0D));
    }
    return repaired;
  }

  @ConfigDescription("Meditating underground slowly repairs the pickaxes on your hotbar.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "Durability each hotbar pickaxe gets back per second at levels 1, 2 and 3.", impact = "Higher values repair faster.")
    int[] repairByLevel = {3, 6, 10};
  }
}
