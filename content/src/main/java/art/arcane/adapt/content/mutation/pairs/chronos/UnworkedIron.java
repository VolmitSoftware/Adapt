package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.AnvilCostPort;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Enchanting, second ability: a chrono bottle used on an anvil opens a minute in which every job
 * costs at most a few levels. Each level above that cap is paid with stored time when the result is taken.
 */
public final class UnworkedIron extends PairAbility<UnworkedIron.Config> {
  private static final Id ANCHORS = Id.adapt("chronos/unworked_iron");
  static final Id CUE = Id.adapt("chronos/unworked_iron");
  private final Map<UUID, Long> unworkedUntil = new ConcurrentHashMap<>();
  private final Map<UUID, Loc> anvils = new ConcurrentHashMap<>();
  private final Map<UUID, Quote> quotes = new ConcurrentHashMap<>();

  /** What the anvil result now showing costs in stored seconds, and the hand whose bottle pays it. */
  private record Quote(int saved, double seconds, Hand hand) {
  }

  public UnworkedIron(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().secondsPerSavedLevelByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.isCancelled() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || clicked == null || e.hand() == null
        || !clicked.type().path().endsWith("anvil") || getActiveLevel(player) <= 0 || !AuraKit.bottles(player)
        || AuraKit.stored(player, e.hand()) < getConfig().openCostSeconds
        || !UseDebounce.mayUse(e)) {
      return;
    }
    if (fire(player, null, clicked.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    if (e == null || e.hand() == null || !AuraKit.spend(player, e.hand(), getConfig().openCostSeconds)) {
      return Outcome.MISSED;
    }
    unworkedUntil.put(player.uuid(), System.currentTimeMillis() + getConfig().windowMillis);
    anvils.put(player.uuid(), e.clickedBlock().location().add(0.5D, 1D, 0.5D));
    int ticks = (int) Math.max(1L, getConfig().windowMillis / 50L);
    if (AnchorPort.current().available()) {
      AnchorPort.current().place(e.clickedBlock().location().add(0.5D, 1.1D, 0.5D), new AnchorSpec(ANCHORS,
          player.uuid().toString(), new FxCue(ChronosCues.AURA, FxArgs.builder().number("ticks", ticks)
          .number("radius", 0.6D).build()), ticks, false));
    }
    ChronosTimeInABottle.blockUseFx(this, e.clickedBlock(), e.clickedBlock().location().add(0.5D, 1D, 0.5D), player);
    cue(e.clickedBlock().location().add(0.5D, 1D, 0.5D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.sound(Sounds.BLOCK_ANVIL_HIT, 0.3F, 0.6F));
    return Outcome.lasting(player, (int) (getConfig().windowMillis / 50L));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareAnvilEvent e) {
    PlayerRef player = e.player();
    Long until = unworkedUntil.get(player.uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      unworkedUntil.remove(player.uuid(), until);
      return;
    }
    quotes.remove(player.uuid());
    int level = getActiveLevel(player);
    int worked = e.repairCost();
    int cap = getConfig().freshCostCap;
    if (level <= 0 || worked <= cap) {
      return;
    }
    double seconds = (worked - cap) * byLevel(getConfig().secondsPerSavedLevelByLevel, level);
    Hand hand = AuraKit.stored(player, Hand.MAIN_HAND) >= seconds ? Hand.MAIN_HAND
        : AuraKit.stored(player, Hand.OFF_HAND) >= seconds ? Hand.OFF_HAND : null;
    if (hand == null) {
      return;
    }
    quotes.put(player.uuid(), new Quote(worked - cap, seconds, hand));
    e.setRepairCost(cap);
    AnvilCostPort.current().show(player, worked, cap);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (e.rawSlot() != 2 || e.viewKind() != InventoryKind.ANVIL || e.action() == InventoryAction.NOTHING
        || e.currentItem() == null || e.currentItem().isEmpty()) {
      return;
    }
    Quote quote = quotes.remove(player.uuid());
    if (quote == null) {
      return;
    }
    if (!AuraKit.spend(player, quote.hand(), quote.seconds())) {
      e.setCancelled(true);
      return;
    }
    cue(anvils.getOrDefault(player.uuid(), player.location()), new FxCue(CUE, FxArgs.builder().number("levels", quote.saved()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.ENCHANT, 8, 0, 0.4D, 0, 0.3D, 0.2D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 0.9F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    unworkedUntil.remove(e.player().uuid());
    quotes.remove(e.player().uuid());
    anvils.remove(e.player().uuid());
  }

  @ConfigDescription("A chrono bottle on an anvil caps your anvil jobs at a few levels for a minute; stored time pays the rest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stored bottle seconds opening the window costs.", impact = "Lower values make opening cheaper.")
    double openCostSeconds = 30D;
    @ConfigDoc(value = "Stored bottle seconds paid for each level above the cap a job would have cost, at levels 1, 2 and 3.", impact = "Lower values make expensive jobs cheaper.")
    double[] secondsPerSavedLevelByLevel = {8D, 6D, 4D};
    @ConfigDoc(value = "How long the wipe holds, in milliseconds.", impact = "Higher values cover more anvil jobs.")
    long windowMillis = 60_000L;
    @ConfigDoc(value = "Highest level cost an anvil job shows during the window.", impact = "Lower values make jobs cost fewer levels and more stored time.")
    int freshCostCap = 5;
  }
}
