package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.asset.Icon;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.Toast;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.value.Id;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Discovery, third ability: every food type you eat for the first time is written down for good.
 * Rare foods count double, every few notes add a maximum heart, and the hearts are a named max health modifier worked
 * out again on learning, level changes, joining and respawning.
 */
public final class TastingNotes extends PairAbility<TastingNotes.Config> {
  static final String TASTED_KEY = "tasted-foods";
  static final String HEART_CUE = "tasting_heart";
  private static final Id HEARTS = Id.adapt("herbalism-tasting-notes-hearts");
  private static final double HEART_HEALTH = 2D;
  private final Map<UUID, Set<String>> tasted = new ConcurrentHashMap<>();

  public TastingNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heartCapByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> {
          if (player.isOnline()) {
            apply(player);
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Id food = e.item().type();
    if (getActiveLevel(player) <= 0 || !AdaptApi.platform().host().items().isEdible(food)) {
      return;
    }
    fire(player, null, player.location(), false, food);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    AdaptApi.scheduler().runEntity(player, () -> apply(player), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerRespawnEvent e) {
    PlayerRef player = e.player();
    AdaptApi.scheduler().runEntity(player, () -> apply(player), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tasted.remove(e.player().uuid());
    e.player().removeModifier(Attributes.MAX_HEALTH, HEARTS);
  }

  @Override
  public Outcome run(BlockUse use) {
    Id food = context(Id.class);
    PlayerRef player = use.player();
    if (food == null) {
      return Outcome.MISSED;
    }
    Set<String> foods = foods(player);
    int before = hearts(foods, use.level());
    if (!foods.add(food.toString())) {
      return Outcome.MISSED;
    }
    Adaptation<?> holder = holder();
    if (holder != null) {
      holder.setStorage(player, TASTED_KEY, String.join(",", foods));
    }
    int after = apply(player, foods, use.level());
    HerbalismFidelity.cue(this, player, "first_taste", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC,
        player, fx -> fx.particle(Particles.SPORE_BLOSSOM_AIR, 1, -0.3D, 1.22D, 0.18D, 0D, 0D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.12F, 1.76F));
    if (after > before) {
      HerbalismFidelity.cue(this, player, HEART_CUE, FxArgs.builder().integer("hearts", after).build(),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player, fx -> fx
              .particle(Particles.HEART, 3, 0D, 2.1D, 0D, 0.25D, 0D)
              .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.5F, 1.2F));
    }
    if (ScreenPort.current().renders(player)) {
      Toast.of(Icon.item(food), Text.key("adapt.herbalism.tasting_notes.title"),
          Text.key("adapt.herbalism.tasting_notes.tasted").with("count", foods.size()))
          .themed(HerbalismFidelity.SKILL).show(player);
    }
    return Outcome.QUIET;
  }

  /** Sets the heart modifier from the notes kept, or clears it when the ability is gone. */
  void apply(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      player.removeModifier(Attributes.MAX_HEALTH, HEARTS);
      return;
    }
    apply(player, foods(player), level);
  }

  private int apply(PlayerRef player, Set<String> foods, int level) {
    int hearts = hearts(foods, level);
    AttributeMod now = player.modifier(Attributes.MAX_HEALTH, HEARTS);
    double wanted = hearts * HEART_HEALTH;
    if (hearts == 0) {
      player.removeModifier(Attributes.MAX_HEALTH, HEARTS);
    } else if (now == null || now.amount() != wanted) {
      player.setTransientModifier(Attributes.MAX_HEALTH, new AttributeMod(HEARTS, wanted, AttributeOperation.ADD_VALUE));
    }
    return hearts;
  }

  /** Notes written down: one for each food, two for each rare food. */
  int notes(Set<String> foods) {
    int notes = 0;
    for (String food : foods) {
      notes += getConfig().rareFoods.contains(food) ? 2 : 1;
    }
    return notes;
  }

  int hearts(Set<String> foods, int level) {
    return Math.min(byLevel(getConfig().heartCapByLevel, level), notes(foods) / Math.max(1, getConfig().foodsPerHeart));
  }

  /** The mutation ability this signature fills; its storage keeps the notes across sessions. */
  private @Nullable Adaptation<?> holder() {
    MutationSlot slot = getSlot();
    return AdaptApi.content().adaptation(slot.pair().child(slot.adaptationKey())).orElse(null);
  }

  Set<String> foods(PlayerRef player) {
    return tasted.computeIfAbsent(player.uuid(), (UUID id) -> {
      Adaptation<?> holder = holder();
      String stored = holder == null ? "" : holder.getStorageString(player, TASTED_KEY, "");
      Set<String> foods = ConcurrentHashMap.newKeySet();
      if (stored != null && !stored.isEmpty()) {
        foods.addAll(Arrays.asList(stored.split(",")));
      }
      return foods;
    });
  }

  @ConfigDescription("Every new food type is noted for good; every few notes add a maximum heart, rare foods counting double.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Notes needed for each extra heart.", impact = "Lower values grow health sooner.")
    int foodsPerHeart = 6;
    @ConfigDoc(value = "Most extra hearts at levels 1, 2 and 3.", impact = "Higher values raise the health ceiling.")
    int[] heartCapByLevel = {2, 3, 4};
    @ConfigDoc(value = "Foods that count double, as namespaced ids.", impact = "Add an id to make that food worth two notes.")
    List<String> rareFoods = new ArrayList<>(List.of("minecraft:enchanted_golden_apple", "minecraft:golden_carrot",
        "minecraft:pufferfish", "minecraft:chorus_fruit", "minecraft:glow_berries", "minecraft:honey_bottle",
        "minecraft:pitcher_pod", "minecraft:suspicious_stew"));
  }
}
