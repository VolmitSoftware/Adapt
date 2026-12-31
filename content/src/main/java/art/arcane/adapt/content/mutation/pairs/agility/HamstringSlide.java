package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Trag'Oul, second ability: a slide into mobs cuts at their legs, laying Curse of Frailty's Weakness and
 * Slowness on each one it passes through.
 */
public final class HamstringSlide extends PairAbility<HamstringSlide.Config> {
  private static final Id CUE = Id.adapt("agility/hamstring");
  private static final Id CUE_LIMP = Id.adapt("agility/hamstring_limp");
  private static final double SHIN_SHARE = 0.18D;
  private static final Id MAGIC = Id.minecraft("magic");
  private final Map<UUID, Wound> wounds = playerState();
  private Subscription moves = Subscription.NONE;
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public HamstringSlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().curseTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().mobsByLevel, level)), 2);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    moves = AgilityMoves.onMove((PlayerRef player, AgilityMoves.MoveKind move) -> {
      if (move == AgilityMoves.MoveKind.KIP) {
        collect(player);
      }
    });
  }

  @Override
  public void unregister() {
    moves.cancel();
    wounds.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || e.finalDamage() <= 0D) {
      return;
    }
    wounds.remove(player.uuid());
    if (e.damager() instanceof MobRef mob && !TargetRules.claimed(mob) && TargetRules.harmable(this, player, mob)
        && !Mutations.farmed(player, mob)) {
      wounds.put(player.uuid(), new Wound(mob.uuid(), Math.min(e.finalDamage(), player.health()), AgilityMoves.now()));
    }
  }

  private void collect(PlayerRef player) {
    Wound wound = wounds.remove(player.uuid());
    if (wound == null || AgilityMoves.now() - wound.at > getConfig().recoveryTicks
        || !(AdaptApi.platform().host().entity(wound.attacker) instanceof MobRef mob) || !withinReach(player, mob)) {
      return;
    }
    int level = getActiveDamageLevel(player, mob);
    if (level > 0 && TargetRules.harmable(this, player, mob)) {
      double amount = wound.damage * byLevel(getConfig().shareByLevel, level) / Math.max(1, getConfig().pulses);
      drain(player, mob, amount, getConfig().pulses);
    }
  }

  private boolean withinReach(PlayerRef player, MobRef mob) {
    return player.isOnline() && !player.isDead() && mob.isValid() && !mob.isDead() && player.location().sameWorld(mob.location())
        && player.location().distance(mob.location()) <= getConfig().leash;
  }

  private void drain(PlayerRef player, MobRef mob, double amount, int left) {
    if (amount <= 0D || left <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(mob, () -> {
      if (!isRuntimeRegistered() || !withinReach(player, mob) || getActiveDamageLevel(player, mob) <= 0
          || !TargetRules.harmable(this, player, mob) || TargetRules.claimed(mob) || Mutations.farmed(player, mob)) {
        return;
      }
      double before = mob.health();
      PeriodicDamage.pulse(mob, () -> AbilityDamage.dealAs(mob, amount, MAGIC, player));
      double taken = Math.min(amount, before - mob.health());
      if (taken > 0D) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (player.isOnline() && !player.isDead() && getActiveLevel(player) > 0) {
            BloodlineDash.restore(player, taken);
          }
        });
        if (left == getConfig().pulses) {
          fx(mob.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), 5, 0D, 0.5D, 0D, 0.15D, 0D);
        }
      }
      drain(player, mob, amount, left - 1);
    }, Math.max(1, getConfig().spacingTicks));
  }

  private record Wound(UUID attacker, double damage, long at) {
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onSlide(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) byLevel(getConfig().curseTicksByLevel, use.level());
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, byLevel(getConfig().mobsByLevel, use.level()),
        () -> AgilityMoves.sliding(player), (LivingRef target) -> {
          if (getActiveDamageLevel(player, target) <= 0) {
            return false;
          }
          target.addEffect(EffectInstance.of(WEAKNESS, ticks, 0));
          target.addEffect(EffectInstance.of(SLOWNESS, ticks, 0));
          Vec3 run = player.velocity().withY(0D);
          Vec3 slide = run.lengthSquared() > 1.0E-4D ? run.normalize() : player.location().direction().withY(0D).normalize();
          FxArgs limpArgs = FxArgs.builder().number("dx", slide.x()).number("dz", slide.z()).number("height", target.height())
              .number("width", target.width()).build();
          FxArgs args = FxArgs.builder().id("ability", getId()).number("dx", slide.x()).number("dz", slide.z())
              .number("height", target.height()).number("width", target.width()).build();
          BlockStateRef floor = target.world().blockAt(target.location()).relative(BlockFace.DOWN).state();
          double shin = target.height() * SHIN_SHARE;
          cue(target.location(), new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
              .particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), 4, 0D, shin, 0D, 0.1D, 0D)
              .particle(Particles.dust(SkillMaterial.TRAGOUL_IVORY, 0.5F), 1, 0D, shin, 0D, 0.05D, 0D)
              .particle(Particles.blockCrack(floor), 2, 0D, 0.05D, 0D, 0.15D, 0.05D));
          FxAttach limp = Fx.attachForClients(this, target, new FxCue(CUE_LIMP, limpArgs), FxKind.AESTHETIC, player);
          if (limp.active()) {
            AdaptApi.scheduler().runEntity(target, limp::end, ticks, limp::end);
          }
          return true;
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A slide into mobs lays Curse of Frailty's Weakness and Slowness on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the incoming hit to reclaim on a recovery jump.", impact = "Higher values punish harder hits more strongly.")
    double[] shareByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Ticks after a hit in which the recovery jump can reclaim health.", impact = "Higher values give longer to jump.")
    int recoveryTicks = 100;
    @ConfigDoc(value = "Damage pulses over which the health returns.", impact = "Higher values spread the return out.")
    int pulses = 12;
    @ConfigDoc(value = "Ticks between bleed pulses.", impact = "Higher values drain more slowly.")
    int spacingTicks = 5;
    @ConfigDoc(value = "Maximum distance to the attacker in blocks.", impact = "Higher values keep the drain alive farther away.")
    double leash = 16D;
    @ConfigDoc(value = "Ticks the curse lasts at levels 1, 2 and 3.", impact = "Higher values keep mobs weak longer.")
    long[] curseTicksByLevel = {40L, 60L, 80L};
    @ConfigDoc(value = "Mobs one slide curses at levels 1, 2 and 3.", impact = "Higher values curse more of a crowd.")
    int[] mobsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks of the slide that curse.", impact = "Higher values curse further along the slide.")
    int sweepTicks = 30;
    @ConfigDoc(value = "How close a mob must come to be cursed, in blocks.", impact = "Higher values curse wider.")
    double reach = 1.5D;
  }
}
