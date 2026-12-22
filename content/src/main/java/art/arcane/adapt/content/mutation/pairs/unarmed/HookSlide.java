package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Unarmed leading Agility, second ability: a bare-handed Slipstream slide that meets a creature you may hurt lands a
 * Titan Fists sprint punch on it and knocks it down. From level 2 the first creature ends the slide in Seismic Throw's
 * grip; at level 3 the slide carries on and trips up to three.
 */
public final class HookSlide extends PairAbility<HookSlide.Config> {
  static final Id CUE = UnarmedDeclarations.cue("hook_slide");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private final Map<UUID, Sweep> sweeps = playerState();
  private Subscription slides = Subscription.NONE;

  public HookSlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    requires(Slipstream.ID, TitanFists.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().downTicksByLevel, level) * 50D, 1), 1);
    statLore(v, onOff(level >= getConfig().grabLevel), 2);
    statLore(v, byLevel(getConfig().tripsByLevel, level), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    slides = Slipstream.onSlide(this::slid);
  }

  @Override
  public void unregister() {
    slides.cancel();
    for (Sweep sweep : List.copyOf(sweeps.values())) {
      if (sweep.task != null) {
        sweep.task.cancel();
      }
    }
    sweeps.clear();
    super.unregister();
  }

  private void slid(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player) || sweeps.containsKey(player.uuid())
        || !readyToFire(player)) {
      return;
    }
    Sweep sweep = new Sweep();
    sweeps.put(player.uuid(), sweep);
    step(player, sweep);
    if (sweeps.get(player.uuid()) == sweep) {
      sweep.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, sweep), 1L, 1L, () -> finish(player, sweep));
    }
  }

  /** One tick of the slide: trips each new creature it meets at foot height until the slide or its trips run out. */
  private void step(PlayerRef player, Sweep sweep) {
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    int level = getActiveLevel(player);
    if (!player.isOnline() || level <= 0 || slipstream == null || !slipstream.sliding(player)
        || sweep.ticks++ > getConfig().maxSweepTicks) {
      finish(player, sweep);
      return;
    }
    int most = byLevel(getConfig().tripsByLevel, level);
    Loc feet = player.location();
    for (LivingRef target : UnarmedKit.foes(this, player, feet, getConfig().reach, UnarmedKit.MAX_CREATURES)) {
      if (sweep.tripped.size() >= most) {
        break;
      }
      if (Math.abs(target.location().y() - feet.y()) > getConfig().footHeight || !sweep.met.add(target.uuid())) {
        continue;
      }
      if (sweep.first == null) {
        fire(player, target, target.location(), false, sweep);
        if (sweep.first == null) {
          finish(player, sweep);
          return;
        }
      } else if (trip(player, target, level)) {
        sweep.tripped.add(target.uuid());
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Sweep sweep = context(Sweep.class);
    PlayerRef player = use.player();
    if (sweep == null || !(use.target() instanceof LivingRef target) || !trip(player, target, use.level())) {
      return Outcome.MISSED;
    }
    sweep.first = target;
    sweep.tripped.add(target.uuid());
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** The sprint punch and the knockdown; false when a raised shield or a missing Titan Fists stops the punch. */
  private boolean trip(PlayerRef player, LivingRef target, int level) {
    TitanFists titan = PairAbility.owned(TitanFists.ID, TitanFists.class);
    if (titan == null || (target instanceof PlayerRef blocker && blocker.isBlocking())
        || !titan.titanHit(player, target)) {
      return false;
    }
    titan.sprintPunch(player, target, true, false);
    knockDown(player, target, byLevel(getConfig().downTicksByLevel, level));
    addStat(player, "unarmed.hook-slide.trips", 1);
    show(player, target);
    return true;
  }

  /** Mobs are dazed; a player, or a mob a daze refuses, is slowed instead, bosses for half as long. */
  private void knockDown(PlayerRef player, LivingRef target, int ticks) {
    if (target instanceof PlayerRef) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
    } else if (!Roots.daze(this, target, ticks, player)) {
      target.addEffect(EffectInstance.of(SLOWNESS, TargetRules.isBoss(target) ? ticks / 2 : ticks,
          getConfig().mobSlowAmplifier));
    }
  }

  /** The slide is over: from the grab level the first creature tripped ends up in Seismic Throw's grip. */
  private void finish(PlayerRef player, Sweep sweep) {
    if (!sweeps.remove(player.uuid(), sweep)) {
      return;
    }
    if (sweep.task != null) {
      sweep.task.cancel();
    }
    LivingRef first = sweep.first;
    SeismicThrow grapple = UnarmedKit.grapple(player);
    if (first != null && grapple != null && getActiveLevel(player) >= getConfig().grabLevel && first.isValid()
        && !first.isDead() && UnarmedKit.bareHanded(player)
        && grapple.grab.grab(player, first, grapple.getActiveLevel(player))) {
      addStat(player, "unarmed.hook-slide.grabs", 1);
    }
  }

  private void show(PlayerRef player, LivingRef target) {
    Loc contact = FxAnchors.contact(target, player.location());
    Vec3 heading = UnarmedKit.flatLook(player);
    double floor = target.location().y() - contact.y();
    cue(contact, new FxCue(CUE, FxArgs.builder().vector("direction", heading).number("floor", floor).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.1D, 0.1D)
            .particle(Particles.POOF, 4, 0D, floor + 0.1D, 0D, 0.25D, 0.02D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.9F, 1.0F)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.5F, 1.0F));
  }

  static final class Sweep {
    final Set<UUID> met = new HashSet<>();
    final Set<UUID> tripped = new HashSet<>();
    @Nullable LivingRef first;
    int ticks;
    TaskHandle task;
  }

  @ConfigDescription("A bare-handed Slipstream slide into a creature sprint punches it and knocks it down; from level 2 you end the slide holding it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from your feet a creature is swept, in blocks.", impact = "Higher values catch wider.")
    double reach = 1.2D;
    @ConfigDoc(value = "Most height between your feet and a creature's feet for the slide to reach it, in blocks.", impact = "Lower values let a jump clear the slide sooner.")
    double footHeight = 0.6D;
    @ConfigDoc(value = "Ticks a mob stays knocked down at levels 1, 2 and 3.", impact = "Higher values keep it down longer.")
    int[] downTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Creatures one slide trips at levels 1, 2 and 3.", impact = "Higher values sweep more of a crowd.")
    int[] tripsByLevel = {1, 1, 3};
    @ConfigDoc(value = "Level from which the first creature ends the slide in Seismic Throw's grip.", impact = "Lower values grab sooner.")
    int grabLevel = 2;
    @ConfigDoc(value = "Ticks of a slide that can trip, at most.", impact = "Higher values trip further along a long slide.")
    int maxSweepTicks = 30;
    @ConfigDoc(value = "Ticks a tripped player stays slowed.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 15;
    @ConfigDoc(value = "Slowness amplifier on a tripped player; 1 is Slowness II.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Slowness amplifier on a mob a daze cannot hold; 3 is Slowness IV.", impact = "Higher values slow it more.")
    int mobSlowAmplifier = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
