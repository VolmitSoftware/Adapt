package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemOverseer;
import art.arcane.adapt.content.adaptation.golemancy.OverseerRules;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Golemancy, third ability: hold an Insight look on a hostile creature for half a second and every
 * combat golem near you piles onto it, faster and harder, slowing it once two of them are on it.
 */
public final class PointedGaze extends PairAbility<PointedGaze.Config> {
  static final Id CUE = Id.adapt("discovery/pointed_gaze");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, Focus> focuses = playerState();

  public PointedGaze(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    setInterval(100);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(reach(level), 0), 1);
    statLore(v, "+" + Format.pc(bonus(level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> look(player));
      }
    }
  }

  private void look(PlayerRef player) {
    int level = getActiveLevel(player);
    GazeTimer.Gaze look = level <= 0 ? null : gaze.look(player, getConfig().gazeRange);
    if (look == null || !pickable(player, look.target())
        || look.heldMillis(System.currentTimeMillis()) < getConfig().gazeMillis) {
      return;
    }
    gaze.forget(player.uuid());
    fire(player, look.target(), null, false);
  }

  private boolean pickable(PlayerRef player, LivingRef target) {
    return (target instanceof PlayerRef || target.has(EntityTrait.ENEMY)) && TargetRules.harmable(this, player, target);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
    release(focuses.remove(e.player().uuid()));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    int level = use.level();
    if (target == null) {
      return Outcome.MISSED;
    }
    List<GolemHandle> golems = PairGolems.near(player, reach(level), getConfig().maxGolems, PointedGaze::fights);
    List<GolemHandle> sent = new ArrayList<>();
    for (GolemHandle golem : golems) {
      if (order(player, golem, target)) {
        sent.add(golem);
      }
    }
    if (sent.isEmpty()) {
      return Outcome.MISSED;
    }
    release(focuses.remove(player.uuid()));
    long until = AdaptApi.clock().millis() + getConfig().focusMillis;
    Focus focus = new Focus(target, until, new ArrayList<>(), new ConcurrentHashMap<>());
    long ticks = Math.max(1L, getConfig().focusMillis / 50L);
    for (GolemHandle golem : sent) {
      focus.bodies().add(golem.entity());
      AdaptAttributeService.get().applyTimed(golem.entity(), getId().toString(), "chase", Attributes.MOVEMENT_SPEED,
          getConfig().chaseSpeedBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    }
    focuses.put(player.uuid(), focus);
    show(player, target, sent);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "discovery.pointed-gaze.sent", sent.size());
    return Outcome.QUIET;
  }

  private boolean order(PlayerRef player, GolemHandle golem, LivingRef target) {
    GolemOverseer overseer = owned(GolemOverseer.ID, GolemOverseer.class);
    if (overseer != null) {
      return overseer.order(golem, target);
    }
    GolemBrain brain = GolemancyRuntime.brain(golem.entity()).orElse(null);
    if (brain == null || !TargetRules.harmable(this, player, target)) {
      return false;
    }
    brain.command(target, AdaptApi.clock().millis() + getConfig().focusMillis);
    return true;
  }

  private void show(PlayerRef player, LivingRef target, List<GolemHandle> sent) {
    Loc from = FxAnchors.hand(player, Hand.MAIN_HAND);
    Loc at = FxAnchors.contact(target, from);
    FxArgs line = FxArgs.builder().vector("from", from.position()).build();
    cue(at, new FxCue(CUE, line), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.2D, 0.02D);
      fx.line(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), from.x() - at.x(), from.y() - at.y(), from.z() - at.z(), 8);
      fx.sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.7F, 0.6F);
      GolemFx.part(this, player, at, PackLook.BEAM, SkillMaterial.GOLEMANCY_IRON, 0.5D, 8);
    });
    int eyes = Math.min(sent.size(), getConfig().maxEyeFlashes);
    for (int i = 0; i < eyes; i++) {
      Loc head = sent.get(i).entity().location().add(0D, sent.get(i).entity().height() * 0.8D, 0D);
      cue(head, new FxCue(CUE, FxArgs.builder().flag("eyes", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.dustBurst(SkillMaterial.DISCOVERY_BRASS, 2, 0.1D, 0.6F));
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    GolemHandle golem = focuses.isEmpty() || !(e.entity() instanceof LivingRef) ? null : PairGolems.of(e.damager());
    Focus focus = golem == null || golem.owner() == null ? null : focuses.get(golem.owner());
    if (focus == null || !focus.target().uuid().equals(e.entity().uuid())) {
      return;
    }
    long now = AdaptApi.clock().millis();
    if (now >= focus.until() || focus.target().isDead()) {
      focuses.remove(golem.owner(), focus);
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(golem.owner());
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    e.setDamage(e.damage() * (1D + bonus(level)));
    focus.hits().put(golem.id(), now);
    focus.hits().values().removeIf((Long at) -> now - at > getConfig().contactMillis);
    if (focus.hits().size() >= getConfig().slowGolems) {
      focus.target().addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    if (focuses.isEmpty()) {
      return;
    }
    UUID dead = e.entity().uuid();
    for (Map.Entry<UUID, Focus> entry : focuses.entrySet()) {
      if (entry.getValue().target().uuid().equals(dead) && focuses.remove(entry.getKey(), entry.getValue())) {
        release(entry.getValue());
      }
    }
  }

  private void release(@Nullable Focus focus) {
    if (focus == null) {
      return;
    }
    for (MobRef body : focus.bodies()) {
      AdaptAttributeService.get().remove(body, getId().toString(), "chase", Attributes.MOVEMENT_SPEED);
    }
  }

  private static boolean fights(GolemHandle golem) {
    return OverseerRules.combatCapable(golem.body(), golem.state().cores());
  }

  @Override
  public void unregister() {
    gaze.clear();
    focuses.values().forEach(this::release);
    focuses.clear();
    super.unregister();
  }

  double reach(int level) {
    return Math.max(1D, byLevel(getConfig().reachByLevel, level));
  }

  double bonus(int level) {
    return Math.max(0D, byLevel(getConfig().damageBonusByLevel, level));
  }

  private record Focus(LivingRef target, long until, List<MobRef> bodies, Map<UUID, Long> hits) {
  }

  @ConfigDescription("Hold your look on a hostile creature and your combat golems nearby attack it together, faster and harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you hold the look before golems go, in milliseconds.", impact = "Lower values send golems faster.")
    long gazeMillis = 500L;
    @ConfigDoc(value = "Farthest a creature can be looked at from, in blocks.", impact = "Higher values pick targets from farther away.")
    double gazeRange = 32D;
    @ConfigDoc(value = "Reach around you in which combat golems answer, at levels 1, 2 and 3, in blocks.", impact = "Higher values send golems from farther away.")
    double[] reachByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Extra damage golems deal to the focus, at levels 1, 2 and 3, as a share.", impact = "Higher values make the focus fall faster.")
    double[] damageBonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "How long golems keep after the creature, in milliseconds.", impact = "Higher values keep golems on it longer.")
    long focusMillis = 10_000L;
    @ConfigDoc(value = "Movement speed golems gain on the way to the focus, as a share.", impact = "Higher values close the distance faster.")
    double chaseSpeedBonus = 0.3D;
    @ConfigDoc(value = "Most golems sent at once.", impact = "Higher values allow bigger packs.")
    int maxGolems = 12;
    @ConfigDoc(value = "Golems that must have hit the focus within contactMillis before it is slowed.", impact = "Lower values slow the focus sooner.")
    int slowGolems = 2;
    @ConfigDoc(value = "How recent a golem's hit must be to count as in contact, in milliseconds.", impact = "Higher values keep the slow going between hits.")
    long contactMillis = 1_000L;
    @ConfigDoc(value = "Slowness level on the focus while golems are in contact, from 0 (Slowness I).", impact = "Higher values slow the focus more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "How long each slow refresh lasts, in ticks.", impact = "Higher values keep the slow after golems let go.")
    int slowTicks = 30;
    @ConfigDoc(value = "Most golem eyes flashed when the gaze lands.", impact = "Higher values flash more golems.")
    int maxEyeFlashes = 6;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
