package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Herbalism leading Crafting, third ability: paper, two flowers and bone meal craft green poultices. Pressing one on
 * heals over a second and clears Poison, Wither and Hunger. A poultice does nothing in anyone else's hands.
 */
public final class GreenPoultice extends PairAbility<GreenPoultice.Config> {
  static final Id RECIPE = Id.adapt("herbalism-green-poultice");
  static final Id PAPER = Id.minecraft("paper");
  static final Id FLOWERS = Id.minecraft("small_flowers");
  private static final DataKey<Byte> POULTICE = DataKey.adapt("green_poultice", DataCodecs.BYTE);
  private static final List<Id> CLEARED = List.of(Id.minecraft("poison"), Id.minecraft("wither"), Id.minecraft("hunger"));
  private static final int TICKS_PER_SECOND = 20;
  private static final long MILLIS_PER_TICK = 50L;

  public GreenPoultice(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("paper"));
    Ingredient flower = new Ingredient.Tag(FLOWERS);
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(Ingredient.of(PAPER), flower, flower,
        Ingredient.of(Id.minecraft("bone_meal"))), AdaptApi.platform().host().items().create(PAPER, 2)));
    registerPairItem("green_poultice", () -> poultices(1));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  /** {@code amount} poultices: marked paper that only a holder of this ability can press on. */
  ItemRef poultices(int amount) {
    ItemRef poultice = AdaptApi.platform().host().items().create(PAPER, amount);
    poultice.setDisplayName(TextFormat.GREEN + Text.key(getLocalizationKey() + ".item").resolve());
    poultice.setMaxStackSize(getConfig().stackSize);
    poultice.data().set(POULTICE, (byte) 1);
    return poultice;
  }

  static boolean is(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && PAPER.equals(item.type()) && item.data().get(POULTICE) != null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (RECIPE.equals(e.recipeKey())) {
      int level = getActiveLevel(e.player());
      e.setResult(level > 0 ? poultices(byLevel(getConfig().yieldByLevel, level)) : AdaptApi.platform().host().items().empty());
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.action().isRightClick() || e.hand() == null || !is(e.item()) || getActiveLevel(player) <= 0
        || !UseDebounce.mayUse(e)) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    if (fire(player, null, player.location(), false, new Press(e.hand()))) {
      UseDebounce.bound(e);
    }
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Press press = context(Press.class);
    PlayerRef player = use.player();
    ItemRef held = press == null ? null : press.hand() == Hand.OFF_HAND ? player.inventory().offHand()
        : player.inventory().mainHand();
    if (!is(held)) {
      return Outcome.MISSED;
    }
    ItemRef left = held.amount() > 1 ? held.copyWithAmount(held.amount() - 1) : AdaptApi.platform().host().items().empty();
    if (press.hand() == Hand.OFF_HAND) {
      player.inventory().setOffHand(left);
    } else {
      player.inventory().setMainHand(left);
    }
    for (Id effect : CLEARED) {
      player.removeEffect(effect);
    }
    heal(player, byLevel(getConfig().healByLevel, use.level()));
    long cooldown = cooldownMillis(use.level());
    player.setCooldown(PAPER, (int) (cooldown / MILLIS_PER_TICK));
    HudStatus.cooldown(player, this, cooldown);
    HerbalismFidelity.cue(this, player, "green_poultice", FxArgs.builder().integer("ticks", getConfig().healTicks).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), 8, 0D, 1.1D, 0D, 0.25D, 0D)
            .particle(Particles.HAPPY_VILLAGER, 4, 0D, 1.2D, 0D, 0.3D, 0D)
            .chord(Id.minecraft("block.moss.place"), 0.8F, 1.0F, Id.minecraft("item.bottle.fill"), 0.3F, 1.3F));
    return Outcome.QUIET;
  }

  /** {@code amount} health in even pulses over {@link Config#healTicks}, the first one now. */
  private void heal(PlayerRef player, double amount) {
    int pulses = Math.max(1, getConfig().healPulses);
    double each = amount / pulses;
    long gap = Math.max(1L, getConfig().healTicks / pulses);
    player.heal(each);
    for (int pulse = 1; pulse < pulses; pulse++) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isValid() && player.health() > 0D) {
          player.heal(each);
        }
      }, gap * pulse);
    }
  }

  private record Press(Hand hand) {
  }

  @ConfigDescription("Paper, two flowers and bone meal craft green poultices that heal over a second and clear Poison, Wither and Hunger.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health one poultice heals at levels 1, 2 and 3, in half hearts.", impact = "Higher values heal more per poultice.")
    double[] healByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Poultices one craft makes at levels 1, 2 and 3.", impact = "Higher values make more per flower.")
    int[] yieldByLevel = {2, 2, 3};
    @ConfigDoc(value = "Largest stack of poultices.", impact = "Higher values fit more in one slot.")
    int stackSize = 16;
    @ConfigDoc(value = "Ticks the heal is spread over.", impact = "Lower values heal faster; burst damage inside it still kills.")
    int healTicks = TICKS_PER_SECOND;
    @ConfigDoc(value = "Heal pulses spread over the heal time.", impact = "More pulses heal more smoothly.")
    int healPulses = 4;

    public Config() {
      cooldownMillisByLevel = new long[] {10000L, 8000L, 6000L};
    }
  }
}
