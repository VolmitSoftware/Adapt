package art.arcane.adapt.content.adaptation.chronos.upgraded;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.adaptation.chronos.ChronosBottle;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.adaptation.chronos.ChronosRestoration;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.pairs.chronos.RecallKit;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Time in a Bottle, Accelerate and Overtime fused: carried chrono bottles hold and gather far more time, the passive
 * aura reaches further and hits harder, and beneficial potions on you last much longer. Sneak and right-click a block
 * with a clock to restore what explosions, fire and endermen destroyed around it, paid in stored bottle time.
 */
public class TimeLord extends SkillUpgrade<TimeLord.Config> {
  public static final Id ID = Id.adapt("chronos/upgrade/time_lord");
  public static final Id RESTORED = ChronosCues.TIME_LORD_RESTORED;
  /** The pack dial hand laid flat on the block's top face. */
  private static final Quat FLAT = Quat.axisAngle(1, 0, 0, (float) (-Math.PI / 2.0D));

  private static final ChronosTimeInABottle.Config DEFAULT_BOTTLE = new ChronosTimeInABottle.Config();
  private static final Id CLOCK = Id.minecraft("clock");
  private static final List<ExtensionCap> CAPS = new CopyOnWriteArrayList<>();
  private static final List<BiPredicate<PlayerRef, Id>> SKIPS = new CopyOnWriteArrayList<>();

  private record ExtensionCap(Predicate<EffectInstance> aged, double cap) {
  }

  private final ChronosBottle bottle = new ChronosBottle(this, this::bottleConfig,
      () -> getConfig().bottleCapacityMultiplier, () -> getConfig().bottleChargeMultiplier,
      (PlayerRef p, ChronosBottle.TimeSpendResult result) -> {
        addStat(p, "chronos.time-lord.bottle-seconds-spent", result.spentSeconds());
        cue(p, MutationCue.WORK);
      }, playerState(), playerState());
  private final ChronosAura aura = new ChronosAura(this, new ChronosAura.Tuning() {
    @Override
    public long pulseIntervalMillis() {
      return getConfig().auraPulseMillis;
    }

    @Override
    public int maxPlayersPerPass() {
      return ChronosAura.HARD_MAX_PLAYERS_PER_PASS;
    }

    @Override
    public int maxSamplesPerPass() {
      return ChronosAura.HARD_MAX_SAMPLES_PER_PASS;
    }

    @Override
    public int samples(int level) {
      return getConfig().auraSamplesBase + (level * getConfig().auraSamplesPerLevel);
    }

    @Override
    public double radius(int level) {
      return getAuraRadius(level);
    }

    @Override
    public double radiusScale(PlayerRef player) {
      return 1D;
    }

    @Override
    public double growChance(int level) {
      return Math.min(1D, getConfig().auraGrowChanceBase + (level * getConfig().auraGrowChancePerLevel));
    }

    @Override
    public double cookBoost(int level) {
      return Math.min(0.9D, getConfig().auraCookBoostBase + (level * getConfig().auraCookBoostPerLevel));
    }

    @Override
    public boolean crops(PlayerRef player) {
      return true;
    }

    @Override
    public boolean furnaces(PlayerRef player) {
      return true;
    }

    @Override
    public boolean brewing(PlayerRef player) {
      return true;
    }

    @Override
    public void accelerated(PlayerRef player, int count) {
      addStat(player, "chronos.time-lord.blocks-accelerated", count);
    }
  }, playerState());
  private final ChronosRestoration restoration = new ChronosRestoration(this, new ChronosRestoration.Tuning() {
    @Override
    public long windowMillis(int level) {
      return getRestoreWindowMillis(level);
    }

    @Override
    public double radius(int level) {
      return getRestoreRadius(level);
    }

    @Override
    public long longestWindowMillis() {
      return getRestoreWindowMillis(getMaxLevel());
    }

    @Override
    public double recordRadius() {
      return getConfig().restoreRecordRadius;
    }

    @Override
    public int maxLoggedBlocks() {
      return getConfig().restoreMaxLoggedBlocks;
    }

    @Override
    public double chargeSeconds() {
      return Math.max(1D, getConfig().restoreChargeSeconds);
    }

    @Override
    public int blocksPerCharge() {
      return Math.max(1, getConfig().restoreBlocksPerCharge);
    }
  });
  private final ChronosEffectStretch stretch = new ChronosEffectStretch(this, playerState(), (PlayerRef p, int bonus) -> {
    addStat(p, "chronos.time-lord.seconds-extended", bonus / 20D);
    cue(p, MutationCue.BOON);
  });

  public TimeLord() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("clock"));
    setInterval(1000);
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, ChronosTimeInABottle.EXTENSION);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getBottleCapacity(level), 0) + "s", 1);
    statLore(v, Format.f(getAuraRadius(level), 1), 2);
    statLore(v, Format.pc(getPotionExtension(level), 0), 3);
    statLore(v, Format.f(getRestoreRadius(level), 0), 4);
    statLore(v, Format.duration(getRestoreWindowMillis(level), 0), 5);
    statLore(v, Math.max(1, getConfig().restoreBlocksPerCharge), 6);
    statLore(v, TextFormat.RED, "- ", Format.f(getConfig().restoreChargeSeconds, 0) + "s", 7);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    bottle.tick();
    aura.tick();
    restoration.tick(System.currentTimeMillis());
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    bottle.forget(e);
    aura.forget(e.player().uuid());
    stretch.forget(e.player().uuid());
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    bottle.interact(e);
    restore(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityExplodeEvent e) {
    restoration.exploded(e.blocks(), null, System.currentTimeMillis());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockExplodeEvent e) {
    restoration.exploded(e.blocks(), e.block(), System.currentTimeMillis());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    restoration.burned(e.block(), System.currentTimeMillis());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityChangeBlockEvent e) {
    restoration.changed(e.entity(), e.block(), e.to(), System.currentTimeMillis());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemSpawnEvent e) {
    restoration.itemSpawned(e.item(), e.location(), System.currentTimeMillis());
  }

  private void restore(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || clicked == null
        || !p.isSneaking() || RecallKit.clickTaken(e)
        || !CLOCK.equals(p.inventory().mainHand().type())) {
      return;
    }
    if (restore(p, clicked)) {
      e.setCancelled(true);
    }
  }

  private boolean restore(PlayerRef p, BlockRef clicked) {
    Adaptation.BlockActionContext context = resolveInteractContext(p, clicked.location());
    if (context == null || restoration.isRestoring(p) || BuildBatches.isRunning(p)) {
      return false;
    }
    int level = context.level();
    restoration.restore(p, clicked, level, System.currentTimeMillis(),
        (ChronosRestoration.Outcome outcome) -> report(p, clicked, getRestoreRadius(level), outcome));
    return true;
  }

  private void report(PlayerRef p, BlockRef center, double radius, ChronosRestoration.Outcome outcome) {
    if (outcome.restored() > 0) {
      addStat(p, "chronos.time-lord.blocks-restored", outcome.restored());
      cue(p, MutationCue.WORK);
      restoredFx(p, center, radius, outcome.restored());
    }
    Text message = switch (outcome.shortfall()) {
      case NOTHING -> Text.key("adapt.upgrade.chronos.time_lord.restore_nothing");
      case NO_TIME -> Text.key("adapt.upgrade.chronos.time_lord.restore_no_time");
      case DROPS_MISSING -> Text.key("adapt.upgrade.chronos.time_lord.restore_drops_missing");
      case NONE -> outcome.stop() == BuildResult.Stop.PROTECTED ? Text.key("adapt.upgrade.chronos.time_lord.restore_protected") : null;
    };
    String restored = outcome.restored() > 0
        ? Text.key("adapt.upgrade.chronos.time_lord.restored").withMarkup("count", String.valueOf(outcome.restored())).resolve()
        : "";
    if (message == null) {
      HudStatus.show(p, TextFormat.AQUA + restored);
    } else if (restored.isEmpty()) {
      HudStatus.show(p, TextFormat.RED + message.resolve());
    } else {
      HudStatus.show(p, TextFormat.AQUA + restored + TextFormat.GRAY + " · " + TextFormat.RED + message.resolve());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEntityEvent e) {
    bottle.interactEntity(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    double cap = extensionCap(e.newEffect());
    stretch.stretch(e, (PlayerRef p, Id type) -> ChronosOvertime.BENEFICIAL.contains(type) && !skipped(p, type),
        new ChronosEffectStretch.Stretch((int level) -> Math.min(getPotionExtension(level), cap),
            getConfig().potionMaxBonusTicks, getConfig().potionMinimumDurationTicks, getConfig().potionMaximumBaseDurationTicks));
  }

  /** Caps the potion stretch's share at {@code cap} on effects {@code aged} accepts; the lowest matching cap wins. */
  public static Subscription capExtension(Predicate<EffectInstance> aged, double cap) {
    ExtensionCap entry = new ExtensionCap(aged, cap);
    CAPS.add(entry);
    return () -> CAPS.remove(entry);
  }

  /** Leaves an effect unstretched when {@code skip} accepts the player and effect type. */
  public static Subscription skipStretch(BiPredicate<PlayerRef, Id> skip) {
    SKIPS.add(skip);
    return () -> SKIPS.remove(skip);
  }

  static double extensionCap(@Nullable EffectInstance effect) {
    double cap = Double.MAX_VALUE;
    if (effect == null) {
      return cap;
    }
    for (ExtensionCap entry : CAPS) {
      if (entry.aged().test(effect)) {
        cap = Math.min(cap, Math.max(0D, entry.cap()));
      }
    }
    return cap;
  }

  static boolean skipped(PlayerRef player, Id type) {
    for (BiPredicate<PlayerRef, Id> skip : SKIPS) {
      if (skip.test(player, type)) {
        return true;
      }
    }
    return false;
  }

  /** Spends up to {@code seconds} whole seconds from the player's carried bottles and returns what was spent. */
  public int spendBottleSeconds(PlayerRef player, int seconds) {
    int spend = (int) Math.min(seconds, Math.floor(ChronosRestoration.storedSeconds(player.inventory())));
    return spend > 0 && ChronosRestoration.spendCharge(player.inventory(), spend) ? spend : 0;
  }

  private ChronosTimeInABottle.Config bottleConfig() {
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation instanceof ChronosTimeInABottle original) {
        return original.getConfig();
      }
    }
    return DEFAULT_BOTTLE;
  }

  public double getBottleCapacity(int level) {
    return bottle.getMaxStoredSeconds(level);
  }

  public double getAuraRadius(int level) {
    return getConfig().auraRadiusBase + (level * getConfig().auraRadiusPerLevel);
  }

  /** The finished restoration: a brass dial closing on the clicked block's top face, and a bell. */
  private void restoredFx(PlayerRef p, BlockRef center, double radius, int count) {
    Loc top = new Loc(center.world(), center.x() + 0.5D, center.y() + 1.0D, center.z() + 0.5D);
    ChronosCues.play(this, top, RESTORED, FxArgs.builder().number("radius", radius).integer("count", count).build(), p,
        (FxEmitter fx) -> {
          for (int i = 0; i < 8; i++) {
            double turn = i * Math.PI / 4.0D;
            fx.particle(ChronosCues.fallingSand(), 1, Math.cos(turn) * 0.6D, 0.05D, Math.sin(turn) * 0.6D, 0, 0);
          }
          fx.sound(Sounds.BLOCK_BELL_RESONATE, 0.4F, 0.8F);
        });
    ChronosCues.packCard(this, top.add(0.0D, 0.04D, 0.0D), p, PackLook.TIME_HAND, null, 1.0D, FLAT, 10);
  }

  double getRestoreRadius(int level) {
    return getConfig().restoreRadiusBase + (level * getConfig().restoreRadiusPerLevel);
  }

  long getRestoreWindowMillis(int level) {
    double seconds = switch (Math.max(1, Math.min(3, level))) {
      case 1 -> getConfig().restoreWindowSecondsLevel1;
      case 2 -> getConfig().restoreWindowSecondsLevel2;
      default -> getConfig().restoreWindowSecondsLevel3;
    };
    return (long) (seconds * 1000D);
  }

  public double getPotionExtension(int level) {
    return Math.min(getConfig().potionMaxExtension, getConfig().potionExtensionBase + (level * getConfig().potionExtensionPerLevel));
  }

  @ConfigDescription("Chrono bottles hold and gather far more time, the time aura is stronger, and potions on you last much longer.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "How many times more time a bottle holds than Time in a Bottle allows.", impact = "Higher values store more time per bottle.")
    double bottleCapacityMultiplier = 3;
    @ConfigDoc(value = "How many times faster bottles gather time than with Time in a Bottle.", impact = "Higher values fill bottles sooner.")
    double bottleChargeMultiplier = 2;
    @ConfigDoc(value = "Time between two aura pulses, in milliseconds.", impact = "Lower values pulse more often at more server cost.")
    long auraPulseMillis = 2000;
    @ConfigDoc(value = "Aura radius before level scaling, in blocks.", impact = "Higher values reach further.")
    double auraRadiusBase = 7;
    @ConfigDoc(value = "Aura radius added per level, in blocks.", impact = "Higher values widen the aura at higher levels.")
    double auraRadiusPerLevel = 1.5;
    @ConfigDoc(value = "Blocks sampled per pulse before level scaling.", impact = "Higher values accelerate more blocks each pulse.")
    int auraSamplesBase = 6;
    @ConfigDoc(value = "Blocks sampled per pulse added per level.", impact = "Higher values reward higher levels more.")
    int auraSamplesPerLevel = 2;
    @ConfigDoc(value = "Chance a sampled crop grows a stage, before level scaling.", impact = "Higher values grow crops faster.")
    double auraGrowChanceBase = 0.45;
    @ConfigDoc(value = "Crop growth chance added per level.", impact = "Higher values reward higher levels more.")
    double auraGrowChancePerLevel = 0.1;
    @ConfigDoc(value = "Share of a cook or brew skipped per hit, before level scaling.", impact = "Higher values finish cooking sooner; capped at 0.9.")
    double auraCookBoostBase = 0.35;
    @ConfigDoc(value = "Cook and brew share added per level.", impact = "Higher values reward higher levels more.")
    double auraCookBoostPerLevel = 0.1;
    @ConfigDoc(value = "Beneficial potion extension before level scaling, as a share of its duration.", impact = "Higher values make potions last longer.")
    double potionExtensionBase = 0.5;
    @ConfigDoc(value = "Potion extension added per level.", impact = "Higher values reward higher levels more.")
    double potionExtensionPerLevel = 0.25;
    @ConfigDoc(value = "Highest potion extension at any level, as a share of its duration.", impact = "Caps the extension.")
    double potionMaxExtension = 1.5;
    @ConfigDoc(value = "Most ticks added to one potion.", impact = "Higher values let long potions gain more.")
    int potionMaxBonusTicks = 12000;
    @ConfigDoc(value = "Shortest potion that gets extended, in ticks.", impact = "Higher values ignore short pulsing effects.")
    int potionMinimumDurationTicks = 60;
    @ConfigDoc(value = "Longest potion that gets extended, in ticks.", impact = "Lower values leave near-permanent effects alone.")
    int potionMaximumBaseDurationTicks = 72000;
    @ConfigDoc(value = "How long destroyed blocks can still be restored at level 1, in seconds.", impact = "Higher values let older damage be restored.")
    double restoreWindowSecondsLevel1 = 60;
    @ConfigDoc(value = "How long destroyed blocks can still be restored at level 2, in seconds.", impact = "Higher values let older damage be restored.")
    double restoreWindowSecondsLevel2 = 120;
    @ConfigDoc(value = "How long destroyed blocks can still be restored at level 3, in seconds.", impact = "Higher values let older damage be restored.")
    double restoreWindowSecondsLevel3 = 300;
    @ConfigDoc(value = "Restoration radius before level scaling, in blocks.", impact = "Higher values restore a wider area.")
    double restoreRadiusBase = 4;
    @ConfigDoc(value = "Restoration radius added per level, in blocks.", impact = "Higher values widen restoration at higher levels.")
    double restoreRadiusPerLevel = 2;
    @ConfigDoc(value = "Stored bottle seconds one restoration charge costs.", impact = "Higher values make restoration drain bottles faster.")
    double restoreChargeSeconds = 60;
    @ConfigDoc(value = "Blocks one restoration charge restores.", impact = "Higher values make restoration cheaper.")
    int restoreBlocksPerCharge = 16;
    @ConfigDoc(value = "Blocks destroyed within this distance of a holder are remembered, in blocks.", impact = "Higher values remember damage further away at more server cost.")
    double restoreRecordRadius = 32;
    @ConfigDoc(value = "Most destroyed blocks remembered across the server.", impact = "Higher values remember more at more memory cost.")
    int restoreMaxLoggedBlocks = 20000;
  }
}
