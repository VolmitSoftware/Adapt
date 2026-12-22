package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.api.world.UseDebounce;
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
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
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
  /** The headings, in degrees off the player's own, that one, two and three called pets land along. */
  private static final double[][] FANS = {{0D}, {-20D, 20D}, {-40D, 0D, 40D}};
  private static final int[][] RING = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}, {2, 0},
      {-2, 0}, {0, 2}, {0, -2}};
  private static final Id LEASH_KNOT = Id.minecraft("entity.leash_knot.place");
  private static final DataKey<List<String>> PETS = DataKey.adapt("collared_pets", DataCodecs.STRING_LIST);

  public PetCollar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(TamingBeastRecall.ID);
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(Ingredient.of(LEATHER), Ingredient.of(Id.minecraft("iron_nugget"))),
        AdaptApi.platform().host().items().create(LEATHER, 1)));
    registerPairItem("pet_collar", this::collar);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().petsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.HIGH)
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
        || !player.uuid().equals(pet.tameOwner()) || getActiveLevel(player) <= 0 || !UseDebounce.mayUse(e)) {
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
    UseDebounce.bound(e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.MAIN_HAND && e.action().isRightClick() && e.clickedBlock() == null) {
      recall(e);
    }
  }

  private void recall(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if ((BindingRoute.bound() || player.isSneaking()) && player.inventory().mainHand().data().get(COLLAR) != null
        && getActiveLevel(player) > 0 && Parents.learned(player, TamingBeastRecall.ID) && UseDebounce.mayUse(e)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<EntityRef> pets = new ArrayList<>();
    for (String id : kept(player)) {
      EntityRef pet = AdaptApi.platform().host().entity(UUID.fromString(id));
      if (pet != null && pet.isValid()) {
        pets.add(pet);
      }
    }
    double[] fan = FANS[Math.max(0, Math.min(pets.size(), FANS.length) - 1)];
    int called = 0;
    for (int index = 0; index < pets.size(); index++) {
      EntityRef pet = pets.get(index);
      Loc spot = spotAhead(player, fan[Math.min(index, fan.length - 1)]);
      if (spot == null) {
        continue;
      }
      Vec3 back = player.location().position().subtract(spot.position());
      float yaw = (float) Math.toDegrees(Math.atan2(-back.x(), back.z()));
      Loc landing = spot.withRotation(yaw, 0F);
      pet.teleport(landing, TeleportCause.PLUGIN);
      Id ground = landing.world().blockAt(landing.add(0D, -1D, 0D)).type();
      cue(landing, new FxCue(CraftingPairCues.COLLAR_CALL, FxArgs.builder().number("neck", pet.height() * 0.8D)
          .number("front", pet.width() * 0.5D).number("yaw", yaw).id("ground", ground).build()), FxPriority.TRANSITION,
          FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
              .particle(Particles.blockCrack(landing.world().blockAt(landing.add(0D, -1D, 0D)).state()), 4, 0, 0.05D, 0,
                  0.2D, 0.05D)
              .particle(Particles.WAX_OFF, 1, 0, pet.height() * 0.8D, 0, 0D, 0D));
      if (called < 3) {
        SpeciesSounds.of(pet.type(), SpeciesSounds.Voice.AMBIENT).ifPresent((Id voice) ->
            fx(landing, FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(voice, 0.5F, 1.0F));
      }
      called++;
    }
    if (called > 0) {
      fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(LEASH_KNOT, 0.6F, 1.1F);
    }
    return called > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /**
   * A safe standing spot for a called pet in front of {@code player}: along the level heading turned {@code turn}
   * degrees, 1.5 then 2 then 1 block out, each tried level, one and two up and one down; else the nearest safe spot
   * beside the player but never their own block; null when none is safe.
   */
  static @Nullable Loc spotAhead(PlayerRef player, double turn) {
    Loc base = player.location();
    Vec3 heading = PairFx.flat(base.direction());
    double radians = Math.toRadians(turn);
    Vec3 along = new Vec3(heading.x() * Math.cos(radians) - heading.z() * Math.sin(radians), 0D,
        heading.x() * Math.sin(radians) + heading.z() * Math.cos(radians));
    for (double distance : new double[]{1.5D, 2D, 1D}) {
      for (int up : new int[]{0, 1, 2, -1}) {
        Loc candidate = base.add(along.multiply(distance)).add(0D, up, 0D);
        if (safe(candidate) && !sameColumn(candidate, base)) {
          return candidate.withY(candidate.blockY());
        }
      }
    }
    for (int up = 0; up <= 2; up++) {
      for (int[] offset : RING) {
        Loc candidate = base.add(offset[0], up, offset[1]);
        if (safe(candidate)) {
          return candidate.withY(candidate.blockY());
        }
      }
    }
    return null;
  }

  private static boolean sameColumn(Loc a, Loc b) {
    return a.blockX() == b.blockX() && a.blockZ() == b.blockZ();
  }

  private static boolean safe(Loc at) {
    WorldRef world = at.world();
    return world.blockAt(at).isPassable() && world.blockAt(at.add(0D, 1D, 0D)).isPassable()
        && world.blockAt(at.add(0D, -1D, 0D)).isSolid();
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
    int[] petsByLevel = {2, 4, 6};

    public Config() {
      cooldownMillisByLevel = new long[]{25_000L, 18_000L, 12_000L};
    }
  }
}
