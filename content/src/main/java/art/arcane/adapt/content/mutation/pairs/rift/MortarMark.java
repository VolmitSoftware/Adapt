package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.architect.BrickbatHits;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Architect, second ability: a Brickbat hit tags the creature for Phase Step as a sneak hit would, from
 * any range the brick reached. The swap it sets up reaches farther, slows a swapped mob and brings the brick back.
 */
public final class MortarMark extends PairAbility<MortarMark.Config> {
  static final Id CUE = Id.adapt("rift/mortar_mark");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int MAX_PENDING = 256;

  private final Map<UUID, Landed> landed = new ConcurrentHashMap<>();
  private Subscription hits = Subscription.NONE;
  private Subscription reach = Subscription.NONE;
  private Subscription swaps = Subscription.NONE;

  private record Landed(BrickbatHits.Throw hit, long atMillis) {
  }

  public MortarMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    requires(PhaseStep.ID, ArchitectBrickbat.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    hits = ArchitectBrickbat.onHit(this::struck);
    reach = PhaseStep.swapReach(this::extraReach);
    swaps = PhaseStep.onSwap(this::swapped);
    BrickbatHits.onModded(getId(), this::remember);
  }

  @Override
  public void unregister() {
    hits.cancel();
    reach.cancel();
    swaps.cancel();
    BrickbatHits.onModded(getId(), (BrickbatHits.Throw ignored) -> {
    });
    landed.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bonusRangeByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50L, 1), 2);
  }

  /** Notes which throw struck which creature, so the swap can bring that brick back. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BrickbatHits.Throw hit = BrickbatHits.of(e);
    if (hit != null) {
      remember(hit);
    }
  }

  private void remember(BrickbatHits.Throw hit) {
    LivingRef target = hit.target();
    if (target == null || getActiveLevel(hit.thrower()) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    if (landed.size() >= MAX_PENDING) {
      landed.values().removeIf((Landed old) -> now - old.atMillis() > getConfig().tagMillis);
    }
    landed.put(target.uuid(), new Landed(hit, now));
  }

  /** Brickbat's own checks have passed: the hit becomes a Phase Step tag. */
  private void struck(PlayerRef owner, LivingRef target) {
    if (getActiveLevel(owner) > 0 && !target.isDead()) {
      fire(owner, target, target.location(), false, target);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = context(LivingRef.class);
    PlayerRef player = use.player();
    PhaseStep phase = PairAbility.owned(PhaseStep.ID, PhaseStep.class);
    if (target == null || phase == null || phase.getActiveLevel(player) < getConfig().minPhaseStepLevel
        || !phase.tag(player, target, getId(), getConfig().tagMillis)) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.max(1L, getConfig().tagMillis / 50L);
    double width = Math.max(0.3D, target.width() * 0.5D + 0.2D);
    FxArgs args = FxArgs.builder().integer("ticks", ticks).number("width", width).flag("swapped", false).build();
    cue(target, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter emitter) -> emitter
        .ring(Particles.dust(SkillMaterial.RIFT_VIOLET, 0.6F), width, 12, 0.05D)
        .dustBurst(SkillMaterial.ARCHITECT_MORTAR, 4, 0.2D, 0.7F));
    addStat(player, "rift.mortar-mark.tags", 1);
    return Outcome.QUIET;
  }

  private double extraReach(PlayerRef player, Id source) {
    int level = getActiveLevel(player);
    return level > 0 && getId().equals(source) ? byLevel(getConfig().bonusRangeByLevel, level) : 0D;
  }

  private void swapped(PlayerRef player, LivingRef target, Loc casterFrom, Loc targetTo, Id source) {
    int level = getActiveLevel(player);
    if (level <= 0 || !getId().equals(source)) {
      return;
    }
    if (!(target instanceof PlayerRef) && !target.isDead()) {
      AdaptApi.scheduler().runEntity(target, () -> target.addEffect(EffectInstance.of(SLOWNESS,
          byLevel(getConfig().slowTicksByLevel, level), getConfig().slowAmplifier)));
    }
    Landed brick = landed.remove(target.uuid());
    ArchitectBrickbat brickbat = PairAbility.owned(ArchitectBrickbat.ID, ArchitectBrickbat.class);
    boolean returned = brick != null && brickbat != null && brick.hit().thrower().uuid().equals(player.uuid())
        && brickbat.returnBrick(player, brick.hit());
    if (returned) {
      FxArgs args = FxArgs.builder().integer("ticks", 1).number("width", 0.3D).flag("swapped", true).build();
      cue(player, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
          .sound(Sounds.ENTITY_ITEM_PICKUP, 0.5F, 1.4F));
    }
    addStat(player, "rift.mortar-mark.swaps", 1);
  }

  @ConfigDescription("Brickbat hits tag the creature for Phase Step, so your next blink swaps with it from farther away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to Phase Step's swap range for a Brickbat tag, at levels 1, 2 and 3.", impact = "Higher values swap with creatures farther away.")
    double[] bonusRangeByLevel = {0D, 8D, 16D};
    @ConfigDoc(value = "Slowness on a mob after a swap, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep the swapped mob slow longer.")
    int[] slowTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Slowness amplifier on a swapped mob; 2 is Slowness III.", impact = "Higher values slow the mob more.")
    int slowAmplifier = 2;
    @ConfigDoc(value = "How long a Brickbat tag waits for your blink, in milliseconds.", impact = "Higher values keep the tag longer.")
    long tagMillis = 30_000L;
    @ConfigDoc(value = "Phase Step level needed before a Brickbat hit tags.", impact = "Lower values allow the tag sooner.")
    int minPhaseStepLevel = 2;
  }
}
