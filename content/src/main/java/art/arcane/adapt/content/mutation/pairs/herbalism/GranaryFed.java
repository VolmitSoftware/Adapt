package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.blocks.HerbalismFuel;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Golemancy, second ability: your golems eat a crop from their home chest or a node of yours nearby
 * once a minute, twice as often while fighting, and while fed they work faster and hit harder.
 */
public final class GranaryFed extends PairAbility<GranaryFed.Config> {
  private static final String NAME = "herbalism_granary_fed";
  private static final Id WHEAT = Id.minecraft("wheat");
  private final Map<UUID, Fed> fed = new ConcurrentHashMap<>();
  private Subscription rate = Subscription.NONE;
  private Subscription unbind = Subscription.NONE;

  public GranaryFed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("composter"));
    requires(Forgemaster.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    setInterval(Math.max(50L, getConfig().feedCheckMillis));
    rate = GolemancyRuntime.workRate(this::workRate);
    unbind = GolemancyRuntime.onUnbind((UUID owner, GolemHandle golem) -> fed.remove(golem.id()));
  }

  @Override
  public void unregister() {
    rate.cancel();
    unbind.cancel();
    fed.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().workBonusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageBonusByLevel, level), 0), 2);
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    fed.values().removeIf((Fed meal) -> meal.until() <= now);
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> feedAll(player));
      }
    }
  }

  /** Feeds every loaded golem the player owns whose meal runs out before the next check. */
  void feedAll(PlayerRef owner) {
    GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
    if (registry == null || getActiveLevel(owner) <= 0) {
      return;
    }
    Collection<GolemHandle> golems = registry.loadedOf(owner.uuid());
    for (GolemHandle golem : golems) {
      MobRef body = golem.entity();
      if (body != null && body.isValid() && owner.uuid().equals(golem.owner())) {
        AdaptApi.scheduler().runEntity(body, () -> fire(owner, body, body.location(), false, golem));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    MobRef body = golem == null ? null : golem.entity();
    if (body == null || !body.isValid()) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    long now = AdaptApi.clock().millis();
    Fed meal = fed.get(golem.id());
    long left = meal == null ? 0L : meal.until() - now;
    if (left >= config.feedCheckMillis) {
      return Outcome.MISSED;
    }
    if (eat(golem) <= 0) {
      return Outcome.MISSED;
    }
    long lasts = body.target() != null ? config.combatMealMillis : config.mealMillis;
    long until = now + Math.max(0L, left) + lasts;
    int level = use.level();
    fed.put(golem.id(), new Fed(until, level));
    int ticks = (int) Math.max(1L, (until - now) / 50L);
    AdaptAttributeService.get().applyTimed(body, NAME, "damage", Attributes.ATTACK_DAMAGE,
        byLevel(config.damageBonusByLevel, level), AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    HerbalismFidelity.cue(this, body, "granary_fed", FxArgs.builder().integer("ticks", Math.min(ticks, config.glintTicks)).build(),
        FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.itemCrack(AdaptApi.platform().host().items().create(WHEAT)), 4, 0D, 1.3D, 0D, 0.25D, 0.03D)
            .particle(Particles.HAPPY_VILLAGER, 2, 0D, 1.0D, 0D, 0.4D, 0D)
            .sound(Sounds.BLOCK_COMPOSTER_FILL, 0.35F, 1.1F));
    return Outcome.QUIET;
  }

  private int eat(GolemHandle golem) {
    int eaten = take(golem.homeInventory());
    return eaten > 0 ? eaten : take(golem.nearestNode(getConfig().nodeRadius));
  }

  private static int take(@Nullable InventoryRef stock) {
    return stock == null ? 0 : HerbalismFuel.takeFrom(stock, 1);
  }

  /** The fed golem's work speed; 1 while unfed. */
  double workRate(GolemHandle golem) {
    Fed meal = fed.get(golem.id());
    if (meal == null || meal.until() <= AdaptApi.clock().millis()) {
      return 1D;
    }
    return 1D + byLevel(getConfig().workBonusByLevel, meal.level());
  }

  private record Fed(long until, int level) {
  }

  @ConfigDescription("Your golems eat crops from their home chest or a node nearby, and while fed they work faster and hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra work speed of a fed golem at levels 1, 2 and 3, as a share.", impact = "Higher values make fed golems work faster.")
    double[] workBonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Extra attack damage of a fed golem at levels 1, 2 and 3, as a share.", impact = "Higher values make fed golems hit harder.")
    double[] damageBonusByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Milliseconds one crop keeps a golem fed.", impact = "Higher values make the granary last longer.")
    long mealMillis = 60_000L;
    @ConfigDoc(value = "Milliseconds one crop keeps a golem fed while it has a target.", impact = "Higher values make fighting golems eat less.")
    long combatMealMillis = 30_000L;
    @ConfigDoc(value = "Milliseconds between feed checks.", impact = "Lower values catch hungry golems sooner at a little more cost.")
    long feedCheckMillis = 20_000L;
    @ConfigDoc(value = "Blocks from the golem a node of yours may be to feed it when the home chest is empty.", impact = "Higher values let nodes farther off feed golems.")
    double nodeRadius = 16D;
    @ConfigDoc(value = "Most ticks the green glint shows on a fed golem's hands after it eats.", impact = "Higher values keep the glint longer.")
    int glintTicks = 100;
  }
}
