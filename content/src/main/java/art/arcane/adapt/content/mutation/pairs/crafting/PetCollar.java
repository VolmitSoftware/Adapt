package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.taming.TamingBeastRecall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;

/**
 * Crafting leading Taming, third ability: leather and an iron nugget craft a collar. Put it on a pet, and sneak
 * right-click with another collar to call your collared pets from anywhere in the world.
 */
public final class PetCollar extends PairAbility<PetCollar.Config> {
  static final Id RECIPE = Id.adapt("crafting-pet-collar");
  private static final Id LEATHER = Id.minecraft("leather");
  private static final DataKey<Byte> COLLAR = DataKey.adapt("pet_collar", DataCodecs.BYTE);
  private static final DataKey<List<String>> PETS = DataKey.adapt("collared_pets", DataCodecs.STRING_LIST);
  private Subscription recallKey = Subscription.NONE;

  public PetCollar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(Ingredient.of(LEATHER), Ingredient.of(Id.minecraft("iron_nugget"))),
        AdaptApi.platform().host().items().create(LEATHER, 1)));
    registerPairItem("pet_collar", this::collar);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().petsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PrepareItemCraftEvent e) {
    if (RECIPE.equals(e.recipeKey())) {
      e.setResult(getActiveLevel(e.player()) > 0 ? collar() : AdaptApi.platform().host().items().empty());
    }
  }

  ItemRef collar() {
    ItemRef collar = CraftingDeclarations.stack(CraftingDeclarations.COLLAR, LEATHER);
    collar.setDisplayName(TextFormat.WHITE + Text.key(getLocalizationKey() + ".name").resolve());
    collar.data().set(COLLAR, (byte) 1);
    return collar;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if (e.hand() != Hand.MAIN_HAND || held.data().get(COLLAR) == null || !(e.clicked() instanceof LivingRef pet)
        || !player.uuid().equals(pet.tameOwner()) || getActiveLevel(player) <= 0) {
      return;
    }
    Set<String> pets = kept(player);
    if (pets.contains(pet.uuid().toString()) || pets.size() >= byLevel(getConfig().petsByLevel, getActiveLevel(player))) {
      return;
    }
    pets.add(pet.uuid().toString());
    player.data().set(PETS, new ArrayList<>(pets));
    player.inventory().setMainHand(held.amount() > 1 ? held.copyWithAmount(held.amount() - 1)
        : AdaptApi.platform().host().items().empty());
    e.setCancelled(true);
  }

  @Override
  protected void onRuntimeActivated() {
    recallKey = BindingRoute.on(this, CraftingDeclarations.BIND_PET_RECALL, (PlayerRef p) -> recall(p, false));
  }

  @Override
  public void unregister() {
    recallKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.MAIN_HAND && e.action().isRightClick() && e.clickedBlock() == null
        && BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_PET_RECALL)) {
      recall(e.player(), true);
    }
  }

  private void recall(PlayerRef player, boolean gesture) {
    if ((!gesture || player.isSneaking() && player.inventory().mainHand().data().get(COLLAR) != null)
        && getActiveLevel(player) > 0 && Parents.learned(player, TamingBeastRecall.ID)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int called = 0;
    for (String id : kept(player)) {
      EntityRef pet = AdaptApi.platform().host().entity(UUID.fromString(id));
      if (pet == null || !pet.isValid()) {
        continue;
      }
      pet.teleport(player.location(), TeleportCause.PLUGIN);
      FidelityKit.layer(pet, CraftingDeclarations.LAYER_COLLAR, null, 0, 40);
      called++;
    }
    if (called > 0) {
      cue(player.location(), FxCue.of(CraftingDeclarations.CUE_RIFT_RIPPLE), FxPriority.TRANSITION, FxKind.AESTHETIC,
          player, (FxEmitter unused) -> {
          });
    }
    return called > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    UUID ownerId = e.platformCancelled() ? null : e.entity().tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null) {
      return;
    }
    Set<String> pets = pets(owner);
    if (pets.remove(e.entity().uuid().toString())) {
      owner.data().set(PETS, new ArrayList<>(pets));
    }
  }

  /** The pets {@code owner} has collared, by entity id. */
  static Set<String> pets(PlayerRef owner) {
    List<String> stored = owner.data().get(PETS);
    return stored == null ? new LinkedHashSet<>() : new LinkedHashSet<>(stored);
  }

  /** {@code owner}'s collared pets, less any loaded one that is gone or now belongs to someone else. */
  private static Set<String> kept(PlayerRef owner) {
    Set<String> pets = pets(owner);
    if (pets.removeIf((String id) -> lost(owner, AdaptApi.platform().host().entity(UUID.fromString(id))))) {
      owner.data().set(PETS, new ArrayList<>(pets));
    }
    return pets;
  }

  private static boolean lost(PlayerRef owner, @Nullable EntityRef pet) {
    return pet != null && (!pet.isValid() || pet.isDead() || !owner.uuid().equals(pet.tameOwner()));
  }

  @ConfigDescription("Leather and an iron nugget craft a collar; collared pets answer a sneaking call from anywhere.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pets you can collar at levels 1, 2 and 3.", impact = "Higher values collar more pets.")
    int[] petsByLevel = {1, 2, 3};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 30_000L, 30_000L};
    }
  }
}
