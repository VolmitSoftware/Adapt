package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Rift leading Swords, first ability: a blink that passes through creatures cuts each one with your sword and makes it bleed. */
public final class ThroughCut extends PairAbility<ThroughCut.Config> {
  private static final Id CUE = Id.adapt("rift/through_cut");

  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef source, double dealt) -> { });

  public ThroughCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (!RiftBlinkShifts.blinked(e) || !ItemKinds.isSword(player.inventory().mainHand())
        || !RiftMoves.from(e).sameWorld(e.to()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.to(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    PlayerRef player = use.player();
    ItemRef sword = player.inventory().mainHand();
    if (e == null || !ItemKinds.isSword(sword)) {
      return Outcome.MISSED;
    }
    List<LivingRef> cut = crossed(player, e);
    if (cut.isEmpty()) {
      return Outcome.MISSED;
    }
    double damage = swordDamage(sword.type()) * byLevel(getConfig().damageShareByLevel, use.level());
    int pulses = SwordBleed.procCount(Math.max(0L, getConfig().bleedMillis));
    Loc start = RiftMoves.from(e).add(0D, player.height() * 0.5D, 0D);
    RiftCues.play(this, start, RiftCues.BLINK, RiftCues.path(start, e.to().add(0D, player.height() * 0.5D, 0D)), player,
        (FxEmitter unused) -> {
        });
    int bleedTicks = (int) Math.max(1L, getConfig().bleedMillis / 50L);
    FxArgs cutFacing = RiftCues.facing(e.to().position().subtract(RiftMoves.from(e).position()));
    for (LivingRef target : cut) {
      target.damage(damage, player);
      bleed.start(target, player, Math.max(0.01D, getConfig().bleedDamage), pulses);
      RiftFidelity.layer(target, RiftFidelity.BLEED_LAYER, 1, null, bleedTicks);
      cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE, cutFacing), FxPriority.COMBAT,
          FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
          .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
          .particle(Particles.DAMAGE_INDICATOR, 3, 0D, 0D, 0D, 0.1D, 0.05D)
          .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.7F, 1.3F));
    }
    return Outcome.INSTANT;
  }

  /** The creatures the body sweeps through on the straight line of the blink, nearest the start first. */
  private List<LivingRef> crossed(PlayerRef player, PlayerTeleportEvent e) {
    Vec3 start = RiftMoves.from(e).position().add(0D, player.height() * 0.5D, 0D);
    Vec3 end = e.to().position().add(0D, player.height() * 0.5D, 0D);
    double reach = Math.max(0.1D, getConfig().sweepWidth);
    Box box = new Box(Math.min(start.x(), end.x()) - reach, Math.min(start.y(), end.y()) - reach - 1D,
        Math.min(start.z(), end.z()) - reach, Math.max(start.x(), end.x()) + reach,
        Math.max(start.y(), end.y()) + reach + 1D, Math.max(start.z(), end.z()) + reach);
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : RiftMoves.from(e).world().entitiesIn(box, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      if (!(entity instanceof LivingRef living) || living.uuid().equals(player.uuid()) || living.isDead()
          || living.has(EntityTrait.ARMOR_STAND) || isProtectedFriendly(player, living)
          || (living instanceof PlayerRef ? !canPVP(player, living.location()) : !canPVE(player, living.location()))) {
        continue;
      }
      Vec3 middle = living.location().position().add(0D, living.height() * 0.5D, 0D);
      if (distanceToSegment(middle, start, end) <= reach + (living.width() * 0.5D)) {
        found.add(living);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef living) -> living.location().position().distanceSquared(start)));
    return found.size() > getConfig().maxTargets ? found.subList(0, Math.max(0, getConfig().maxTargets)) : found;
  }

  static double distanceToSegment(Vec3 point, Vec3 start, Vec3 end) {
    Vec3 line = end.subtract(start);
    double lengthSquared = line.lengthSquared();
    double along = lengthSquared <= 0.000001D ? 0D
        : Math.max(0D, Math.min(1D, point.subtract(start).dot(line) / lengthSquared));
    return point.distance(start.add(line.multiply(along)));
  }

  static double swordDamage(Id sword) {
    return switch (sword.isMinecraft() ? sword.path() : "") {
      case "netherite_sword" -> 8D;
      case "diamond_sword" -> 7D;
      case "iron_sword" -> 6D;
      case "stone_sword" -> 5D;
      default -> 4D;
    };
  }

  @ConfigDescription("A blink through creatures cuts each with your sword and starts a bleed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your sword's damage each cut deals at levels 1, 2 and 3.", impact = "Higher values make the cuts hit harder.")
    double[] damageShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How far from the blink's line a creature is still cut, in blocks, beyond its own width.", impact = "Higher values cut creatures beside the path too.")
    double sweepWidth = 0.6D;
    @ConfigDoc(value = "Most creatures one blink cuts.", impact = "Higher values let long blinks through crowds cut more.")
    int maxTargets = 8;
    @ConfigDoc(value = "How long each bleed lasts, in milliseconds.", impact = "Higher values deal more bleed damage.")
    long bleedMillis = 3_000L;
    @ConfigDoc(value = "Damage each bleed pulse deals, every quarter second.", impact = "Higher values make the bleed hurt more.")
    double bleedDamage = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
