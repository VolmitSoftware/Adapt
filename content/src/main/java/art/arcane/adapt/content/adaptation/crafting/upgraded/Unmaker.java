package art.arcane.adapt.content.adaptation.crafting.upgraded;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.Compaction;
import art.arcane.adapt.content.adaptation.crafting.CraftingCompactor;
import art.arcane.adapt.content.adaptation.crafting.CraftingRefusals;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Deconstruction, Ore Reconstruction and Compactor fused: break items and blocks into parts, recraft ores, and compact
 * full stacks by sneaking and swapping hands anywhere, with no Crafting Table in sight.
 */
public class Unmaker extends SkillUpgrade<Unmaker.Config> {
  public static final Id ID = Id.adapt("crafting/upgrade/unmaker");

  private static final List<BiPredicate<PlayerRef, ItemRef>> DECONSTRUCT_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, InventoryRef>> COMPACT_PASSES = new CopyOnWriteArrayList<>();
  private static final List<Predicate<ItemRef>> DENIED = new CopyOnWriteArrayList<>();
  private static final Map<Id, Predicate<PlayerRef>> YIELDS = new ConcurrentHashMap<>();

  private final Compaction compaction = new Compaction(this);
  private Subscription compactKey = Subscription.NONE;
  private final Cooldowns cooldowns = cooldowns();

  public Unmaker() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("grindstone"));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, CraftingCompactor.MATERIALS, CraftingCompactor.BATCH, CraftingCompactor.RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    grantedLore(v, level);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    compactKey = BindingRoute.on(this, CraftingDeclarations.BIND_COMPACT, (PlayerRef p) -> pressed(p, false));
  }

  @Override
  public void unregister() {
    compactKey.cancel();
    super.unregister();
  }

  /**
   * Called before an item is deconstructed; a listener that returns true takes the item over and the normal breakdown
   * does not run.
   */
  public static Subscription onDeconstruct(BiPredicate<PlayerRef, ItemRef> listener) {
    return add(DECONSTRUCT_LISTENERS, listener);
  }

  /** Runs over the player's inventory before each compaction. */
  public static Subscription beforeCompact(BiConsumer<PlayerRef, InventoryRef> pass) {
    return add(COMPACT_PASSES, pass);
  }

  /** Items that are never deconstructed. */
  public static Subscription deny(Predicate<ItemRef> refused) {
    return add(DENIED, refused);
  }

  /** The sneak swap-hands gesture is left to {@code source} while {@code claims} holds; a later call for the same source replaces it. */
  public static void yieldWhen(Id source, Predicate<PlayerRef> claims) {
    YIELDS.put(source, claims);
  }

  /**
   * Whether deconstructing {@code item} is refused or a listener took it over; deconstruction checks this before the
   * normal breakdown.
   */
  public static boolean intercepted(PlayerRef player, ItemRef item) {
    if (denied(item)) {
      return true;
    }
    for (BiPredicate<PlayerRef, ItemRef> listener : DECONSTRUCT_LISTENERS) {
      if (listener.test(player, item)) {
        return true;
      }
    }
    return false;
  }

  /** The parts {@code block} breaks into, as its item deconstructs; null when refused or it yields nothing. */
  public static @Nullable List<ItemRef> parts(BlockStateRef block) {
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    ItemRef item = AdaptApi.platform().host().items().create(block.type(), 1);
    if (deconstruction == null || item.isEmpty() || denied(item)) {
      return null;
    }
    List<ItemRef> parts = deconstruction.getDeconstructionOfferings(item);
    return parts.isEmpty() ? null : parts;
  }

  private static boolean denied(ItemRef item) {
    for (Predicate<ItemRef> refused : DENIED) {
      if (refused.test(item)) {
        return true;
      }
    }
    return false;
  }

  private static <T> Subscription add(List<T> hooks, T hook) {
    hooks.add(hook);
    return () -> hooks.remove(hook);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerSwapHandItemsEvent e) {
    if (!BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_COMPACT)) {
      return;
    }
    for (Predicate<PlayerRef> claims : YIELDS.values()) {
      if (claims.test(e.player())) {
        return;
      }
    }
    if (pressed(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean pressed(PlayerRef p, boolean gesture) {
    if ((gesture && !p.isSneaking()) || p.hasOpenContainer()) {
      return false;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }
    if (!cooldowns.isReady(p.uuid(), getCooldownMillis(level))) {
      return refused(p, gesture, CraftingRefusals.NOT_READY);
    }

    for (BiConsumer<PlayerRef, InventoryRef> pass : COMPACT_PASSES) {
      pass.accept(p, p.inventory());
    }
    int blocks = compaction.compact(p);
    if (blocks <= 0) {
      return refused(p, gesture, CraftingRefusals.NOTHING_TO_COMPACT);
    }
    long cooldown = getCooldownMillis(level);
    cooldowns.mark(p.uuid(), cooldown);
    HudStatus.cooldown(p, this, cooldown);
    addStat(p, "crafting.unmaker.blocks-compacted", blocks);
    cue(p, MutationCue.WORK);
    cue(p.location().add(0, 1, 0), new FxCue(CraftingDeclarations.CUE_COMPACT, FxArgs.builder().integer("blocks", blocks)
            .vector("direction", p.location().direction()).flag("hand", true).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, Math.min(12, 3 + blocks), 0, 0.2D, 0, 0.25D, 0.15D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.4F, 1.2F));
    return true;
  }

  /** A refused press of the Compact key fizzles and says why; the shared sneak + swap gesture stays silent and passes through. */
  private boolean refused(PlayerRef p, boolean gesture, String reasonKey) {
    if (gesture) {
      return false;
    }
    HudStatus.show(p, this, Text.key(reasonKey));
    FxPresets.failFizzle(this, p);
    return true;
  }

  long getCooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  @ConfigDescription("Break items and blocks into parts, recraft ores, and compact full stacks anywhere.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Time between compactions before level scaling, in milliseconds.", impact = "Higher values make compacting slower to repeat.")
    long cooldownMillisBase = 4000;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values let higher levels compact more often.")
    long cooldownMillisPerLevel = 1000;
  }
}
