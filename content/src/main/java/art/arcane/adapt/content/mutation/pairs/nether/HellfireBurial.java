package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBlood;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/** Nearby fire deaths feed the reservoir and leave a short-lived pyre on the ground. */
public final class HellfireBurial extends PairAbility<HellfireBurial.Config> {
  public HellfireBurial(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heartsByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().reach, 0), 2);
    statLore(v, byLevel(getConfig().pyreTicksByLevel, level) / 20, 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    DamageCause cause = e.cause();
    if (e.platformCancelled() || victim instanceof PlayerRef
        || (cause != DamageCause.LAVA && cause != DamageCause.FIRE && cause != DamageCause.FIRE_TICK)) {
      return;
    }
    PlayerRef player = nearest(victim.location());
    if (player != null) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    double blood = byLevel(getConfig().heartsByLevel, use.level()) * 2D;
    double stored = TragoulBlood.fill(AdaptApi.content().skill(Id.adapt("tragoul")).orElse(null), use.player(), blood);
    Loc at = use.at();
    int ticks = byLevel(getConfig().pyreTicksByLevel, use.level());
    double radius = getConfig().pyreRadius;
    boolean pyre = at != null && ticks > 0 && radius > 0D && getConfig().pyreDamage > 0D;
    if (pyre) {
      PlayerRef player = use.player();
      NetherKit.searField(this, player, "hellfire-burial", new NetherKit.Disc(at, radius),
          getConfig().pyreDamage, ticks, 10, (LivingRef mob) -> enemy(player, mob));
      for (EntityRef near : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
        if (near instanceof LivingRef mob && enemy(player, mob)
            && mob.location().distanceSquared(at) <= radius * radius && canDamageTarget(player, mob)) {
          mob.addEffect(EffectInstance.of(WEAKNESS, ticks, 0));
        }
      }
    }
    if (stored <= 0D) {
      return pyre ? Outcome.INSTANT : Outcome.MISSED;
    }
    if (at != null) {
      cue(at.add(0D, 0.6D, 0D),
          new FxCue(NetherDeclarations.Cues.SOUL_TO_GAUGE,
          FxArgs.builder().entity("target", use.player().uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
          use.player(), (FxEmitter fallback) -> fallback.burst(Particles.SOUL, 8, 0.4D));
    }
    return Outcome.INSTANT;
  }

  private static final Id WEAKNESS = Id.minecraft("weakness");

  private static boolean enemy(PlayerRef player, LivingRef mob) {
    return mob.has(EntityTrait.MONSTER) && !(mob instanceof PlayerRef) && mob.isValid() && !mob.isDead()
        && !TargetRules.claimed(mob) && !TargetRules.isBoss(mob) && !TargetRules.isAlly(player, mob);
  }

  private @Nullable PlayerRef nearest(Loc at) {
    double reach = getConfig().reach;
    PlayerRef best = null;
    double bestDistance = reach * reach;
    for (EntityRef nearby : at.world().nearbyEntities(at.position(), reach, reach, reach)) {
      if (nearby instanceof PlayerRef player && getActiveLevel(player) > 0) {
        double distance = player.location().distanceSquared(at);
        if (distance <= bestDistance) {
          best = player;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Fire deaths fill your blood reservoir, weaken nearby hostiles and leave a searing pyre.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hearts of blood each burned mob stores, at levels 1, 2 and 3.", impact = "Higher values fill the reservoir faster.")
    double[] heartsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "How near the mob must die, in blocks.", impact = "Higher values catch deaths further away.")
    double reach = 8D;
    @ConfigDoc(value = "Duration of a burial pyre in ticks.", impact = "Longer durations keep the ground hot for longer.")
    int[] pyreTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Radius of a burial pyre in blocks.", impact = "Larger values cover more ground.")
    double pyreRadius = 2.5D;
    @ConfigDoc(value = "Damage per second to hostiles standing in the pyre.", impact = "Zero disables pyres.")
    double pyreDamage = 3D;
  }
}
