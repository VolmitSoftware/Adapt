package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingPreferences;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Pickaxe, second ability: a Bulwark Bash into a stone wall instead of a creature breaks a face of
 * stone ahead of you, as Tunnel Bore does, and the stone goes to your inventory.
 */
public final class BreachBash extends PairAbility<BreachBash.Config> {
  private final Map<UUID, Long> sprintedAt = new ConcurrentHashMap<>();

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
  public void sprint(PlayerToggleSprintEvent e) {
    if (e.isSprinting() && getActiveLevel(e.player()) > 0) {
      sprintedAt.put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void left(PlayerQuitEvent e) {
    sprintedAt.remove(e.player().uuid());
  }

  /**
   * Bulwark Bash's rule: sprinting now or a moment ago (the client drops sprint on crouch), and sneaking only when the
   * player's Bulwark Bash asks for it.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void struck(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || block == null || !PickaxeBore.STONE.contains(block.type())
        || !BlockingShields.isShield(p.inventory().offHand()) || p.hasCooldown(BlockingShields.SHIELD)
        || !sneakingAsAsked(p) || !recentlySprinting(p) || p.isOnGround() || p.fallDistance() <= 0.08F
        || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, null, block.location(), Mutations.farmed(block), e);
  }

  private boolean recentlySprinting(PlayerRef p) {
    Long at = sprintedAt.get(p.uuid());
    return p.isSprinting() || (at != null && System.currentTimeMillis() - at <= getConfig().recentSprintMillis);
  }

  private static boolean sneakingAsAsked(PlayerRef p) {
    BlockingBulwarkBash bash = PairAbility.owned(BlockingBulwarkBash.ID, BlockingBulwarkBash.class);
    return p.isSneaking() || bash == null || !bash.preferenceEnabled(p, BlockingPreferences.SNEAK);
  }

  @Override
  public void unregister() {
    sprintedAt.clear();
    super.unregister();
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
    List<BlockRef> stone = new ArrayList<>();
    for (int across = left; across < left + width; across++) {
      for (int up = bottom; up < bottom + height; up++) {
        BlockRef block = face == BlockFace.UP || face == BlockFace.DOWN ? origin.relative(across, 0, up) : origin.relative(across * sideX, up, across * sideZ);
        if (PickaxeBore.STONE.contains(block.type()) && canBlockBreak(p, block.location())) {
          stone.add(block);
        }
      }
    }
    if (stone.isEmpty()) {
      return Outcome.MISSED;
    }
    stone.sort(Comparator.comparingDouble((BlockRef block) -> block.location().distanceSquared(origin.location())));
    if (!GuardFx.breakWave(p, stone, (BlockRef block) -> breach(p, block))) {
      stone.forEach((BlockRef block) -> breach(p, block));
    }
    p.setCooldown(BlockingShields.SHIELD, getConfig().shieldCooldownTicks);
    HudStatus.cooldown(p, this, getConfig().shieldCooldownTicks * 50L);
    cue(origin.location().add(0.5D, 0.5D, 0.5D), new FxCue(BlockingDeclarations.CUE_BREACH, FxArgs.builder().id("block", origin.type()).vector("direction", origin.location().position().add(0.5D, 0.5D, 0.5D).subtract(p.eyeLocation().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
        .particle(Particles.blockCrack(origin.state()), 20, 0, 0.6D, 0.6D, 0.6D, 0.05D)
        .sound(Sounds.BLOCK_STONE_BREAK, 1F, 0.7F));
    return Outcome.INSTANT;
  }

  private void breach(PlayerRef p, BlockRef block) {
    if (!PickaxeBore.STONE.contains(block.type())) {
      return;
    }
    List<ItemRef> drops = Mutations.farmed(block) ? List.of() : block.drops(p.inventory().mainHand(), p);
    Loc at = block.location().add(0.5D, 0.5D, 0.5D);
    block.setType(Id.minecraft("air"), true);
    for (ItemRef drop : drops) {
      CaughtArrows.give(p, drop, at);
    }
  }

  @ConfigDescription("A shield crit into stone breaks a face of it and sends the stone to your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the face broken at levels 1, 2 and 3.", impact = "Higher values break more stone.")
    int[] faceWidthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Height of the face broken at levels 1, 2 and 3.", impact = "Higher values break more stone.")
    int[] faceHeightByLevel = {2, 2, 3};
    @ConfigDoc(value = "Ticks the shield waits after a breach, as after a Bulwark Bash.", impact = "Higher values breach less often.")
    int shieldCooldownTicks = 160;
    @ConfigDoc(value = "How long after sprinting a breach still counts as a sprinting one, in milliseconds.", impact = "Higher values forgive crouching out of the sprint for longer.")
    long recentSprintMillis = 900L;
  }
}
