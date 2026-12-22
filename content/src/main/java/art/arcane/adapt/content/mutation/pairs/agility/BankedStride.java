package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Chronos, third ability: when a Slipstream run ends for any reason its bonus is banked for a while,
 * and the next sprint starts at the banked bonus instead of from nothing. At top speed, and for a few seconds after,
 * attacks recover faster.
 */
public final class BankedStride extends PairAbility<BankedStride.Config> {
  private static final Id CUE = Id.adapt("agility/banked_stride");
  private static final String SLOT = "banked-stride";
  private static final long PULSE_MILLIS = 1_000L;
  private final Map<UUID, Bank> banks = playerState();
  private Subscription resets;

  public BankedStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    setInterval(PULSE_MILLIS);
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
  protected void onRuntimeActivated() {
    if (resets != null) {
      resets.cancel();
    }
    resets = Slipstream.onReset(this::runEnded);
  }

  @Override
  public void unregister() {
    if (resets != null) {
      resets.cancel();
      resets = null;
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().bankMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().attackSpeedByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().graceMillis, 0), 3);
  }

  private void runEnded(PlayerRef player, double bonus) {
    if (isRuntimeRegistered() && bonus > 0D && getActiveLevel(player) > 0 && survives(player.gameMode())) {
      fire(player, null, player.location(), false, new Ended(bonus));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Ended ended = context(Ended.class);
    Slipstream stream = AgilityMoves.slipstream();
    if (ended == null || stream == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().bankMillisByLevel, use.level());
    banks.put(player.uuid(), new Bank(ended.bonus(), AgilityMoves.now() + Math.max(1L, millis / 50L)));
    stream.seed(player.uuid(), ended.bonus());
    HudStatus.duration(player.uuid(), this, System.currentTimeMillis(), millis);
    FxCue cue = new FxCue(CUE, FxArgs.builder().flag("banked", true).number("share", Slipstream.bonusShare(player)).build());
    cue(player, cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.6F), 4, 0D, 0.9D, 0D, 0.2D, 0D)
        .sound(Sounds.BLOCK_SAND_STEP, 0.4F, 1.4F));
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  /** Drops a spent or stale bank, and at top speed keeps the attack speed grant running for the grace after. */
  private void pulse(PlayerRef player) {
    Slipstream stream = AgilityMoves.slipstream();
    int level = getActiveLevel(player);
    Bank bank = banks.get(player.uuid());
    if (bank != null && (level <= 0 || stream == null || stream.bonus(player) > 0D || AgilityMoves.now() >= bank.expiresAt())) {
      forget(player.uuid(), stream != null && stream.bonus(player) <= 0D);
    }
    if (level <= 0 || stream == null || !stream.atFullSpeed(player)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED,
        byLevel(getConfig().attackSpeedByLevel, level), AttributeOperation.ADD_MULTIPLIED_BASE,
        Math.max(1L, getConfig().graceMillis / 50L));
    cue(player, new FxCue(CUE, FxArgs.builder().flag("banked", false).number("share", 1D).build()), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.5F), 2,
            FxAnchors.handOffset(player, Hand.MAIN_HAND).x(), FxAnchors.HAND_HEIGHT,
            FxAnchors.handOffset(player, Hand.MAIN_HAND).z(), 0.05D, 0D));
  }

  /** Clears the bank and, when {@code unseed}, the run start it set on Slipstream. */
  private void forget(UUID player, boolean unseed) {
    if (banks.remove(player) == null) {
      return;
    }
    Slipstream stream = AgilityMoves.slipstream();
    if (unseed && stream != null) {
      stream.seed(player, 0D);
    }
    HudStatus.clear(player, this, HudGlyph.DURATION);
  }

  private static boolean survives(GameMode mode) {
    return mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    forget(e.player().uuid(), true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player().uuid(), true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    forget(e.player().uuid(), true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerGameModeChangeEvent e) {
    if (!survives(e.newGameMode())) {
      forget(e.player().uuid(), true);
    }
  }

  private record Ended(double bonus) {
  }

  private record Bank(double bonus, long expiresAt) {
  }

  @ConfigDescription("A Slipstream run that ends is banked, and the next sprint starts at its speed; top speed also quickens attacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a run's speed stays banked at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the speed through longer stops.")
    long[] bankMillisByLevel = {30_000L, 60_000L, 120_000L};
    @ConfigDoc(value = "Attack speed added at top speed at levels 1, 2 and 3, as a share of the base.", impact = "Higher values swing faster while running.")
    double[] attackSpeedByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "How long the attack speed lasts after top speed is lost, in milliseconds.", impact = "Higher values keep the faster swings into a fight.")
    long graceMillis = 3_000L;
  }
}
