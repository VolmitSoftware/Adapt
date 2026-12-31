package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

/**
 * Axes leading Rift, third ability: an axe hit on a raised shield, or a sneaking axe hit on a mob hunting you, blinks
 * the target backward through the void to the farthest safe spot in reach, breaking its footing. The blink never
 * passes through a wall.
 */
public final class SplittingBlink extends PairAbility<SplittingBlink.Config> {
  private static final Rgb GHOST = new Rgb(150, 90, 210);
  public SplittingBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null && !e.isCancelled() && engaged(hit.target(), hit.attacker())) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    Vec3 away = target.location().position().subtract(player.location().position());
    Vec3 flat = new Vec3(away.x(), 0D, away.z());
    if (flat.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Loc spot = safeSpot(target.location(), flat.normalize(), byLevel(getConfig().blocksByLevel, use.level()));
    if (spot == null) {
      return Outcome.MISSED;
    }
    Loc from = target.location();
    if (!canInteract(player, spot) || !SafeTeleport.moveEntity(this, player, target, spot)) {
      return Outcome.MISSED;
    }
    MarkPort marks = MarkPort.current();
    if (marks.renders(player)) {
      marks.line(getId().toString(), target.uuid().toString(), player, from.add(0D, target.height() * 0.5D, 0D),
          spot.add(0D, target.height() * 0.5D, 0D), MarkStyle.outline(GHOST), 20);
      AxesKit.cue(this, from, AxesDeclarations.CUE_TEAR, FxArgs.EMPTY, FxPriority.COMBAT, player, () -> {
      });
      AxesKit.cue(this, spot, AxesDeclarations.CUE_TEAR, FxArgs.EMPTY, FxPriority.COMBAT, player, () -> {
      });
      return Outcome.INSTANT;
    }
    fx(from.add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.PORTAL, 16, 0.4D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 0.9F);
    return Outcome.INSTANT;
  }

  /**
   * The farthest spot up to {@code blocks} along {@code direction} with room to stand and ground below, reached with
   * every step before it clear at feet and head height, or null.
   */
  static Loc safeSpot(Loc from, Vec3 direction, int blocks) {
    WorldRef world = from.world();
    Loc spot = null;
    for (int step = 1; step <= blocks; step++) {
      Loc at = from.add(direction.multiply(step));
      if (!RiftBlinkPath.isSafeDestination(at, 1.8D)) {
        break;
      }
      BlockRef feet = world.blockAt(at);
      if (!feet.isPassable() || !feet.relative(0, 1, 0).isPassable()) {
        break;
      }
      BlockRef ground = feet.relative(0, -1, 0);
      if (!feet.isLiquid() && ground.isSolid() && !ground.type().equals(Id.minecraft("magma_block"))
          && !ground.type().equals(Id.minecraft("cactus"))) {
        spot = at;
      }
    }
    return spot;
  }

  /** A raised shield, or a mob hunting the attacker struck while the attacker sneaks. */
  private static boolean engaged(LivingRef target, PlayerRef attacker) {
    if (target instanceof PlayerRef player) {
      return player.isBlocking();
    }
    if (target.isHandRaised() && target.activeItem() != null && BlockingShields.isShield(target.activeItem())) {
      return true;
    }
    return attacker.isSneaking() && target instanceof MobRef mob && mob.target() != null
        && mob.target().uuid().equals(attacker.uuid());
  }

  @ConfigDescription("An axe blow against a raised shield or a crouched strike on your pursuer pushes the target through a short rift. Walls, flames and protected land stop the blink.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the target is blinked back at levels 1, 2 and 3.", impact = "Higher values throw targets farther.")
    int[] blocksByLevel = {2, 3, 4};

    public Config() {
      cooldownMillisByLevel = new long[]{7_000L, 5_000L, 3_000L};
    }
  }
}
