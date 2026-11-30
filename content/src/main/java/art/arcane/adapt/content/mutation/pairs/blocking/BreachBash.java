package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Blocking leading Pickaxe, second ability: a Bulwark Bash into a stone wall instead of a creature breaks a face of
 * stone ahead of you, as Tunnel Bore does, and the stone goes to your inventory.
 */
public final class BreachBash extends PairAbility<BreachBash.Config> {
  public BreachBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().faceWidthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().faceHeightByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void struck(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || block == null || !PickaxeBore.STONE.contains(block.type())
        || !BlockingShields.SHIELD.equals(p.inventory().offHand().type()) || p.hasCooldown(BlockingShields.SHIELD)
        || !p.isSneaking() || !p.isSprinting() || p.isOnGround() || p.fallDistance() <= 0.08F || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, null, block.location(), Mutations.farmed(block), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef p = use.player();
    if (e == null || e.clickedBlock() == null || e.clickedFace() == null) {
      return Outcome.MISSED;
    }
    BlockRef origin = e.clickedBlock();
    BlockFace face = e.clickedFace();
    int sideX = face == BlockFace.NORTH || face == BlockFace.SOUTH || face == BlockFace.UP || face == BlockFace.DOWN ? 1 : 0;
    int sideZ = face == BlockFace.EAST || face == BlockFace.WEST ? 1 : 0;
    int width = byLevel(getConfig().faceWidthByLevel, use.level());
    int height = byLevel(getConfig().faceHeightByLevel, use.level());
    int left = -(width - 1) / 2;
    int bottom = -(height - 1) / 2;
    int broken = 0;
    for (int across = left; across < left + width; across++) {
      for (int up = bottom; up < bottom + height; up++) {
        BlockRef block = face == BlockFace.UP || face == BlockFace.DOWN ? origin.relative(across, 0, up) : origin.relative(across * sideX, up, across * sideZ);
        if (PickaxeBore.STONE.contains(block.type()) && canBlockBreak(p, block.location())) {
          List<ItemRef> drops = Mutations.farmed(block) ? List.of() : block.drops(p.inventory().mainHand(), p);
          block.setType(Id.minecraft("air"), true);
          for (ItemRef drop : drops) {
            CaughtArrows.give(p, drop);
          }
          broken++;
        }
      }
    }
    if (broken == 0) {
      return Outcome.MISSED;
    }
    p.setCooldown(BlockingShields.SHIELD, getConfig().shieldCooldownTicks);
    fx(origin.location().add(0.5D, 0.5D, 0.5D), FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .particle(Particles.blockCrack(origin.state()), 20, 0, 0.6D, 0.6D, 0.6D, 0.05D)
        .sound(Sounds.BLOCK_STONE_BREAK, 1F, 0.7F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A shield crit into stone breaks a face of it and sends the stone to your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the face broken at levels 1, 2 and 3.", impact = "Higher values break more stone.")
    int[] faceWidthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Height of the face broken at levels 1, 2 and 3.", impact = "Higher values break more stone.")
    int[] faceHeightByLevel = {2, 2, 3};
    @ConfigDoc(value = "Ticks the shield waits after a breach, as after a Bulwark Bash.", impact = "Higher values breach less often.")
    int shieldCooldownTicks = 160;
  }
}
