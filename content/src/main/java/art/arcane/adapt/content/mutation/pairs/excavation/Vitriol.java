package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Brewing, third ability: the spade key spends a quarter of a harmful brew on the shovel, and for
 * the window natural stone kin counts as soft ground for every Excavation tool. Dissolved rock drops nothing and gives
 * no XP; ores and anything off the list stay standing. From level 3 the brew clings to the dissolved face and doses
 * hostile mobs that touch it.
 */
public final class Vitriol extends PairAbility<Vitriol.Config> {
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
  private Subscription bound = Subscription.NONE;
  private Subscription soft = Subscription.NONE;

  /** An open window: when it closes, the brew it spent and where the brew still clings. */
  private static final class Window {
    private final long endsAt;
    private final List<EffectInstance> effects;
    private final Rgb colour;
    private final int level;
    private final Map<Loc, Long> clings = new ConcurrentHashMap<>();
    private final Map<UUID, Long> dosed = new ConcurrentHashMap<>();
    private @Nullable TaskHandle watch;

    private Window(long endsAt, List<EffectInstance> effects, Rgb colour, int level) {
      this.endsAt = endsAt;
      this.effects = effects;
      this.colour = colour;
      this.level = level;
    }
  }

  private record Press() {
  }

  public Vitriol(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, level >= getConfig().clingFromLevel ? Format.duration(getConfig().clingMillis, 0) : onOff(false), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, ExcavationDeclarations.SPADE, this::press);
    soft = ExcavationBlocks.addSoftProvider(this::dissolves);
  }

  @Override
  public void unregister() {
    bound.cancel();
    soft.cancel();
    for (Window window : windows.values()) {
      if (window.watch != null) {
        window.watch.cancel();
      }
    }
    windows.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    close(e.player());
  }

  /** The gesture without the mod, or while the spade key still follows swap hands: swap hands, not sneaking. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !BindingRoute.vanilla(player, ExcavationDeclarations.SPADE) || !holds(player)) {
      return;
    }
    press(player);
    e.setCancelled(true);
  }

  /** A shovel swing on dissolvable natural rock breaks it at once, as it would soil. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (open(player) != null && ShovelInHand.resolve(player) != null && dissolvable(e.block().type())
        && !XpProvenance.isPlayerPlaced(e.block())) {
      e.setInstaBreak(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    Window window = open(player);
    BlockRef block = e.block();
    if (e.isCancelled() || window == null || !dissolvable(block.type()) || ExcavationBlocks.isShovelable(block.type())) {
      return;
    }
    if (XpProvenance.isPlayerPlaced(block)) {
      if (BonusBreaks.isActive(player)) {
        e.setCancelled(true);
      }
      return;
    }
    e.setDropItems(false);
    e.setExperience(0);
    fire(player, null, block.center(), false, block);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(BlockDropItemEvent e) {
    if (open(e.player()) != null && dissolvable(e.brokenState().type())) {
      e.items().clear();
    }
  }

  private boolean holds(PlayerRef player) {
    return player.isOnline() && !player.isSneaking() && getActiveLevel(player) > 0
        && ShovelInHand.resolve(player) != null;
  }

  private void press(PlayerRef player) {
    if (holds(player)) {
      fire(player, null, player.location(), false, new Press());
    }
  }

  private boolean dissolves(PlayerRef player, Id type) {
    return open(player) != null && dissolvable(type);
  }

  private boolean dissolvable(Id type) {
    return type.isMinecraft() && getConfig().dissolvable.contains(type.path());
  }

  private @Nullable Window open(PlayerRef player) {
    Window window = windows.get(player.uuid());
    return window != null && window.endsAt > AdaptApi.clock().tick() ? window : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(Press.class) != null) {
      return coat(player, use.level());
    }
    BlockRef block = context(BlockRef.class);
    Window window = open(player);
    if (block == null || window == null) {
      return Outcome.MISSED;
    }
    if (window.level >= getConfig().clingFromLevel && window.clings.size() < getConfig().maxClingCells) {
      window.clings.put(block.center(), AdaptApi.clock().tick() + getConfig().clingMillis / 50L);
    }
    ExcavationFidelity.cue(this, block.center(), "vitriol", FxArgs.builder().color("tint", window.colour)
            .flag("dissolve", true).build(), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(BrewFx.swirl(window.colour), 4, 0, 0, 0, 0.3D, 0.02D)
            .particle(Particles.SMOKE, 2, 0, 0, 0, 0.25D, 0.01D).sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.25F, 1.6F));
    return Outcome.QUIET;
  }

  /** Spends a quarter of a harmful brew and opens the window. */
  private Outcome coat(PlayerRef player, int level) {
    if (open(player) != null) {
      return Outcome.MISSED;
    }
    BrewingDoses.Dose dose = BrewingDoses.find(player, Brews::anyHarmful);
    if (dose == null) {
      HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + ".empty"));
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = List.copyOf(dose.effects());
    BrewingDoses.take(player, dose);
    long ticks = Math.max(1L, byLevel(getConfig().windowMillisByLevel, level) / 50L);
    Window window = new Window(AdaptApi.clock().tick() + ticks, effects, BrewFx.color(effects), level);
    windows.put(player.uuid(), window);
    HudStatus.toggle(player.uuid(), this, true);
    window.watch = AdaptApi.scheduler().repeatEntity(player, () -> watch(player, window), getConfig().clingCheckTicks,
        getConfig().clingCheckTicks, () -> close(player));
    ExcavationFidelity.cue(this, player, "vitriol", FxArgs.builder().color("tint", window.colour)
            .integer("ticks", (int) Math.min(Integer.MAX_VALUE, ticks)).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.particle(BrewFx.swirl(window.colour), 6, 0, 1D, 0, 0.2D, 0.02D)
            .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.4F, 1.2F));
    return Outcome.QUIET;
  }

  /** Doses hostile mobs touching a clinging face and closes the window when it runs out. */
  private void watch(PlayerRef player, Window window) {
    long now = AdaptApi.clock().tick();
    if (windows.get(player.uuid()) != window) {
      if (window.watch != null) {
        window.watch.cancel();
      }
      return;
    }
    window.clings.values().removeIf((Long until) -> until <= now);
    List<EffectInstance> cling = new ArrayList<>(window.effects.size());
    for (EffectInstance effect : window.effects) {
      cling.add(Brews.stretched(effect, getConfig().clingShare));
    }
    double reach = getConfig().clingReach;
    for (Loc cell : window.clings.keySet()) {
      for (EntityRef entity : cell.world().nearbyEntities(cell.position(), reach, reach, reach)) {
        if (entity instanceof LivingRef mob && Digging.hostile(mob)
            && window.dosed.getOrDefault(mob.uuid(), Long.MIN_VALUE) <= now
            && AdaptApi.scheduler().owns(mob)) {
          window.dosed.put(mob.uuid(), now + getConfig().clingDoseGapTicks);
          Brews.dose(this, player, mob, cling);
        }
      }
    }
    if (window.endsAt <= now && window.clings.isEmpty()) {
      close(player);
    }
  }

  private void close(PlayerRef player) {
    Window window = windows.remove(player.uuid());
    if (window == null) {
      return;
    }
    if (window.watch != null) {
      window.watch.cancel();
    }
    HudStatus.toggle(player.uuid(), this, false);
  }

  @ConfigDescription("Press the spade key with a harmful potion ready to spend a quarter of it: for a while your shovel cuts natural stone like soil and leaves ores standing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds the shovel cuts rock at levels 1, 2 and 3.", impact = "Higher values give more digging per quarter.")
    long[] windowMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "Blocks the shovel treats as soft ground during the window.", impact = "Adding blocks lets the shovel dissolve more kinds of rock.")
    List<String> dissolvable = new ArrayList<>(List.of("stone", "deepslate", "andesite", "diorite", "granite", "tuff",
        "calcite", "sandstone"));
    @ConfigDoc(value = "Level from which the brew clings to the dissolved face.", impact = "Lower values give the cling earlier.")
    int clingFromLevel = 3;
    @ConfigDoc(value = "Milliseconds the brew clings to each dissolved block.", impact = "Higher values keep the face dangerous longer.")
    long clingMillis = 5000L;
    @ConfigDoc(value = "Share of the brew's duration a mob touching the face gets.", impact = "Higher values make the cling dose stronger.")
    double clingShare = 0.25D;
    @ConfigDoc(value = "Blocks from a dissolved block's centre a mob counts as touching it.", impact = "Higher values catch mobs further from the face.")
    double clingReach = 1.2D;
    @ConfigDoc(value = "Most dissolved blocks the brew clings to at once.", impact = "Higher values cover larger faces at more cost.")
    int maxClingCells = 64;
    @ConfigDoc(value = "Ticks between checks of the clinging face.", impact = "Lower values dose touching mobs sooner.")
    long clingCheckTicks = 10L;
    @ConfigDoc(value = "Ticks before the same mob can be dosed by the face again.", impact = "Lower values dose a mob more often.")
    long clingDoseGapTicks = 20L;
  }
}
