package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.asset.Icon;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.Toast;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Discovery, third ability: every food you taste for the first time is noted, and every few new foods
 * add one to each meal through Herbalist's Hippo.
 */
public final class TastingNotes extends PairAbility<TastingNotes.Config> {
  private static final String TASTED_KEY = "tasted-foods";
  private final Map<UUID, Set<String>> tasted = new ConcurrentHashMap<>();

  public TastingNotes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
    requires(HerbalismHungryHippo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().foodsPerBonusByLevel, level), 1);
    statLore(v, "+" + getConfig().maxBonus, 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Id food = e.item().type();
    if (getActiveLevel(player) <= 0 || !HerbalismHungryHippo.isFood(food)
        || HerbalismParts.level(HerbalismHungryHippo.ID, player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, food);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tasted.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Id food = context(Id.class);
    PlayerRef player = use.player();
    if (food == null) {
      return Outcome.MISSED;
    }
    Set<String> foods = tasted.computeIfAbsent(player.uuid(), (UUID id) -> stored(use, player));
    boolean fresh = foods.add(food.toString());
    if (fresh) {
      use.adaptation().setStorage(player, TASTED_KEY, String.join(",", foods));
      HerbalismFidelity.cue(this, player, "first_taste", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC,
          player, fx -> fx.particle(Particles.SPORE_BLOSSOM_AIR, 1, -0.3D, 1.22D, 0.18D, 0D, 0D)
              .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.12F, 1.76F));
      if (ScreenPort.current().renders(player)) {
        Toast.of(Icon.item(food), Text.key("adapt.herbalism.tasting_notes.title"),
            Text.key("adapt.herbalism.tasting_notes.tasted").with("count", foods.size())).themed(HerbalismFidelity.SKILL).show(player);
      }
    }
    int bonus = Math.min(getConfig().maxBonus, foods.size() / Math.max(1, byLevel(getConfig().foodsPerBonusByLevel, use.level())));
    if (bonus > 0) {
      HerbalismHungryHippo.feed(player, bonus);
    }
    return fresh || bonus > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static Set<String> stored(BlockUse use, PlayerRef player) {
    String stored = use.adaptation().getStorageString(player, TASTED_KEY, "");
    Set<String> foods = ConcurrentHashMap.newKeySet();
    if (stored != null && !stored.isEmpty()) {
      foods.addAll(Arrays.asList(stored.split(",")));
    }
    return foods;
  }

  @ConfigDescription("Every few new foods you taste add one food point to each meal through Herbalist's Hippo.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "New foods tasted for each bonus point at levels 1, 2 and 3.", impact = "Lower values reach the bonus sooner.")
    int[] foodsPerBonusByLevel = {10, 7, 5};
    @ConfigDoc(value = "Most food points the tasting bonus adds to a meal.", impact = "Higher values make a wide diet fill you more.")
    int maxBonus = 3;
  }
}
