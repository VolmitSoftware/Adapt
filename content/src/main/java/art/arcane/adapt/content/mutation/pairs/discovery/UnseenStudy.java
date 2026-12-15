package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Stealth, first ability: an Insight look tells you whether a creature can see you, and studying one
 * while sneaking makes it lose track of you.
 */
public final class UnseenStudy extends PairAbility<UnseenStudy.Config> {
  private static final int EYE_CLOSED = 1;
  private final GazeTimer gaze = new GazeTimer();
  private final Map<UUID, Long> studiedUntil = playerState();
  private final Map<UUID, Long> lostUntil = playerState();

  public UnseenStudy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(studyMillis(level), 2), 1);
    statLore(v, Format.duration(targetCooldownMillis(level), 0), 2);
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
        AdaptApi.scheduler().runEntity(player, () -> study(player));
      }
    }
  }

  private void study(PlayerRef player) {
    int level = getActiveLevel(player);
    GazeTimer.Gaze look = level <= 0 ? null : gaze.look(player, getConfig().gazeRange);
    if (look == null || look.target() instanceof PlayerRef) {
      return;
    }
    LivingRef target = look.target();
    boolean seen = sees(target, player);
    HudStatus.ambient(player, this, seen ? TextFormat.RED + text("seen").resolve() : TextFormat.GREEN + text("unseen").resolve());
    long now = System.currentTimeMillis();
    Long ready = studiedUntil.get(target.uuid());
    if (seen && player.isSneaking() && look.heldMillis(now) >= studyMillis(level) && (ready == null || ready <= now)) {
      fire(player, target, null, false);
    }
  }

  /** Whether {@code creature} is after the player or has them in its line of sight. */
  static boolean sees(LivingRef creature, PlayerRef player) {
    if (creature instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      return true;
    }
    return creature.hasLineOfSight(player);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (lostUntil.isEmpty() || !(e.target() instanceof PlayerRef player)) {
      return;
    }
    Long until = lostUntil.get(pairKey(e.entity().uuid(), player.uuid()));
    if (until != null && until > System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    gaze.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (!(target instanceof MobRef mob)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    studiedUntil.put(target.uuid(), now + targetCooldownMillis(use.level()));
    lostUntil.put(pairKey(target.uuid(), player.uuid()), now + getConfig().lostMillis);
    if (mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      LoseTarget.drop(mob);
    }
    if (!LayerPort.current().show(target, LayerSpec.of(DiscoveryDeclarations.LAYER_INSIGHT_PLATE).value(EYE_CLOSED)
        .onlyFor(player).forTicks((int) (getConfig().lostMillis / 50L)))) {
      fx(target.location().add(0D, target.height() * 0.8D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
          .only(player).burst(Particles.SMOKE, 1, 0.08D);
    }
    return Outcome.INSTANT;
  }

  private static UUID pairKey(UUID creature, UUID player) {
    return new UUID(creature.getMostSignificantBits() ^ player.getLeastSignificantBits(),
        creature.getLeastSignificantBits() ^ player.getMostSignificantBits());
  }

  @Override
  public void unregister() {
    gaze.clear();
    super.unregister();
  }

  long studyMillis(int level) {
    return Math.max(0L, byLevel(getConfig().studyMillisByLevel, level));
  }

  long targetCooldownMillis(int level) {
    return Math.max(0L, byLevel(getConfig().targetCooldownMillisByLevel, level));
  }

  @ConfigDescription("An Insight look tells you whether a creature sees you; studying it while sneaking makes it lose you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you study a creature while sneaking at levels 1, 2 and 3, in milliseconds.", impact = "Lower values make creatures lose you faster.")
    long[] studyMillisByLevel = {1500L, 1250L, 1000L};
    @ConfigDoc(value = "How long before the same creature can be studied again at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let you shake one creature more often.")
    long[] targetCooldownMillisByLevel = {20_000L, 15_000L, 10_000L};
    @ConfigDoc(value = "How long a studied creature cannot take you as its target again, in milliseconds.", impact = "Higher values keep it off you longer.")
    long lostMillis = 5000L;
    @ConfigDoc(value = "Farthest a creature can be studied from, in blocks.", impact = "Higher values study from farther away.")
    double gazeRange = 24D;
  }
}
