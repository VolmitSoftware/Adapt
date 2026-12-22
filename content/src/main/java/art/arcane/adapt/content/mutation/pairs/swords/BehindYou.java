package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/** Swords leading Rift, third ability: a riposte hit blinks you behind the target. */
public final class BehindYou extends PairAbility<BehindYou.Config> {
  public BehindYou(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("popped_chorus_fruit"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksBehindByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = Ripostes.riposteHit(this, e);
    if (combat != null) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc spot = behind(player, target, byLevel(getConfig().blocksBehindByLevel, use.level()));
    if (spot == null) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    if (!canInteract(player, spot) || !checkRegion(player, spot)) {
      return Outcome.MISSED;
    }
    boolean scheduled = AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead() && player.location().sameWorld(from)
          && player.location().distanceSquared(from) <= 4D && getActiveLevel(player) > 0
          && LungeHelpers.blink(this, LungeHelpers.BLINK, player, spot)) {
        cue(from.add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_RIFT_STREAK, FxArgs.builder()
            .vector("direction", spot.position().subtract(from.position())).number("distance", spot.distance(from)).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx.particle(Particles.PORTAL, 16, 0.3D, 0.5D, 0.3D, 0.2D, 0D));
      }
    });
    return scheduled ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** The spot {@code blocks} past the target on the far side from the player, facing it, or null without room. */
  static @Nullable Loc behind(PlayerRef player, LivingRef target, double blocks) {
    Vec3 at = target.location().position();
    Vec3 away = Ripostes.away(player.location().position(), at, player.location().direction());
    float yaw = (float) Math.toDegrees(Math.atan2(away.x(), -away.z()));
    for (double reach = blocks; reach >= 1D; reach -= 0.5D) {
      Vec3 point = at.add(away.multiply(reach));
      for (int rise = 0; rise <= 1; rise++) {
        Loc feet = new Loc(target.world(), point.x(), Math.floor(at.y()) + rise, point.z(), yaw, 0F);
        BlockRef ground = feet.world().blockAt(feet.blockX(), feet.blockY() - 1, feet.blockZ());
        if (!ground.isPassable() && RiftBlinkPath.isSafeDestination(feet, player.height())) {
          return feet;
        }
      }
    }
    return null;
  }

  @ConfigDescription("A riposte hit blinks you behind the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks past the target you land at levels 1, 2 and 3.", impact = "Higher values put more room between you and its face.")
    double[] blocksBehindByLevel = {2D, 3D, 4D};

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6500L, 5000L};
    }
  }
}
