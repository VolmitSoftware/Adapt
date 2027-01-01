package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Unarmed leading Rift, first ability: a Sucker Punch knocks the mob through a rift to land further along your look. */
public final class PuntThrough extends PairAbility<PuntThrough.Config> {
  private static final int GATE_TICKS = 12;
  public PuntThrough(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef player && e.entity() instanceof LivingRef victim
        && !(victim instanceof PlayerRef) && !victim.has(EntityTrait.BOSS) && UnarmedKit.sprintPunch(player)
        && getActiveLevel(player) > 0) {
      fire(player, victim, victim.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    PlayerRef player = use.player();
    if (victim == null) {
      return Outcome.MISSED;
    }
    Loc landing = landing(victim.location(), UnarmedKit.flatLook(player), byLevel(getConfig().blocksByLevel, use.level()));
    if (landing == null) {
      return Outcome.MISSED;
    }
    Loc from = victim.location();
    Loc exit = landing.add(0D, getConfig().dropBlocks, 0D);
    FxArgs entry = FxArgs.builder().number("alpha", 0D).build();
    FxArgs drop = FxArgs.builder().id("look", UnarmedDeclarations.cue("punt_gate")).vector("direction", UnarmedKit.flatLook(player))
        .build();
    for (Loc gate : List.of(from, exit)) {
      FieldPort.current().open(gate, FieldSpec.builder(AdaptIds.EntityStyles.RIFT_GATE, 1.2D)
          .shape(FieldSpec.Shape.CYLINDER, 2.2D).lifetimeTicks(GATE_TICKS).owner(player).args(gate == from ? entry : drop).build());
    }
    victim.teleport(landing.add(0D, getConfig().dropBlocks, 0D), TeleportCause.PLUGIN);
    cue(from.add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("punt_gate")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.REVERSE_PORTAL, 20, 0.3D, 0.5D, 0.3D, 0.05D, 0D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  /** The farthest safe spot up to {@code blocks} along {@code look}: room for the mob above solid ground; null when none. */
  static @Nullable Loc landing(Loc from, Vec3 look, double blocks) {
    if (look.lengthSquared() < 1.0E-6D) {
      return null;
    }
    for (double distance = blocks; distance >= 1D; distance -= 1D) {
      Loc at = from.add(look.multiply(distance));
      BlockRef feet = at.world().blockAt(at);
      if (feet.isPassable() && feet.relative(0, 1, 0).isPassable() && feet.relative(0, 2, 0).isPassable()
          && feet.relative(0, 3, 0).isPassable()) {
        return at;
      }
    }
    return null;
  }

  @ConfigDescription("A Sucker Punch knocks the mob through a rift to land further along your look, from a height.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the mob is sent along your look at levels 1, 2 and 3.", impact = "Higher values send it farther.")
    double[] blocksByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Blocks above the landing the mob comes out, so it takes fall damage.", impact = "Higher values hurt it more.")
    double dropBlocks = 3D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 7500L, 5000L};
    }
  }
}
