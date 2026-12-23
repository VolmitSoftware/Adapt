package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Agility leading Hunter, third ability: every natural kill refills your air charges and slide, puts you at top speed
 * for a few seconds and marks the nearest hostile creature as your next quarry.
 */
public final class NextQuarry extends PairAbility<NextQuarry.Config> {
  private static final Id CUE = Id.adapt("agility/next_quarry");

  public NextQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("goat_horn"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().topSpeedMillisByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().markRange, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || killer.uuid().equals(victim.uuid())
        || GolemKillCredit.isGolemKill(victim) || getActiveLevel(killer) <= 0
        || (!(victim instanceof PlayerRef) && TargetRules.claimed(victim)) || TargetRules.isAlly(killer, victim)) {
      return;
    }
    fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    boolean refreshed = refill(player, level);
    LivingRef next = nearestHostile(player, e.entity());
    RunItDown chase = PairAbility.owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.FIRST)), RunItDown.class);
    boolean marked = next != null && chase != null && chase.mark(player, next);
    if (!refreshed && !marked) {
      return Outcome.MISSED;
    }
    show(player, level, marked ? next : null);
    addStat(player, "agility.next_quarry.chains", 1);
    return Outcome.QUIET;
  }

  /** Refills the charges and the slide and fills the run to its top speed; whether the player had any of them. */
  private boolean refill(PlayerRef player, int level) {
    boolean any = false;
    Skyrunner sky = AgilityMoves.skyrunner();
    if (AgilityMoves.level(sky, player) > 0) {
      sky.refreshCharge(player);
      any = true;
    }
    Slipstream stream = AgilityMoves.slipstream();
    if (AgilityMoves.level(stream, player) > 0) {
      stream.resetSlide(player.uuid());
      long held = byLevel(getConfig().topSpeedMillisByLevel, level);
      stream.fill(player.uuid(), held);
      // The killing hit ends the sprint on the server; carried, the run keeps its speed until the player sprints again.
      stream.carry(player, held);
      any = true;
    }
    return any;
  }

  /** The nearest hostile creature within the mark range the player may hit, other than the one that just died. */
  private @Nullable LivingRef nearestHostile(PlayerRef player, LivingRef dead) {
    double range = getConfig().markRange;
    LivingRef best = null;
    double bestDistance = range * range;
    for (EntityRef entity : player.nearbyEntities(range, range, range)) {
      if (!(entity instanceof LivingRef living) || living instanceof PlayerRef || living.uuid().equals(dead.uuid())
          || living.isDead() || !(living.has(EntityTrait.ENEMY) || living.has(EntityTrait.MONSTER))
          || TargetRules.claimed(living) || !TargetRules.harmable(this, player, living)) {
        continue;
      }
      double distance = living.location().distanceSquared(player.location());
      if (distance < bestDistance) {
        best = living;
        bestDistance = distance;
      }
    }
    return best;
  }

  /** For the hunter alone: charge pips relighting over the shoulder and a red tracer to the next quarry. */
  private void show(PlayerRef player, int level, @Nullable LivingRef next) {
    Skyrunner sky = AgilityMoves.skyrunner();
    int charges = sky == null ? 0 : sky.getMidAirCharges(AgilityMoves.level(sky, player));
    FxArgs.Builder args = AgilityMoves.args(this).integer("charges", charges);
    if (next != null) {
      args.vector("to", next.location().position().add(0D, next.height() * 0.5D, 0D));
    }
    FxAttach attach = Fx.attachOwn(this, player, new FxCue(CUE, args.build()), FxKind.AESTHETIC);
    if (attach.active()) {
      AdaptApi.scheduler().runEntity(player, attach::end, getConfig().cueTicks);
      return;
    }
    Loc chest = player.location().add(0D, 1D, 0D);
    fx(chest, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.dust(SkillMaterial.AGILITY_AIR, 0.8F), 3 + charges, 0D, 0.4D, 0D, 0.3D, 0D)
        .sound(Sounds.ITEM_GOAT_HORN_SOUND_1, 0.5F, 1.4F);
    if (next != null) {
      Vec3 span = next.location().position().add(0D, next.height() * 0.5D, 0D).subtract(chest.position());
      for (int step = 1; step <= 4; step++) {
        fx(chest.add(span.multiply(step / 5D)), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), 2, 0D, 0D, 0D, 0.05D, 0D);
      }
    }
  }

  @ConfigDescription("A natural kill refills your air charges and slide, holds top speed and marks the next hostile creature as your quarry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds top speed is held after a kill at levels 1, 2 and 3.", impact = "Higher values keep the chase at full pace longer.")
    long[] topSpeedMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Farthest hostile creature a kill marks as the next quarry, in blocks.", impact = "Higher values mark creatures further off.")
    double markRange = 16D;
    @ConfigDoc(value = "Ticks the horn cue stays on the hunter.", impact = "Higher values leave the tracer drawn longer.")
    long cueTicks = 16L;
  }
}
