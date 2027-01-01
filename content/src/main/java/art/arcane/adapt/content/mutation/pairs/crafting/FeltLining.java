package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Crafting leading Stealth, first ability: an armor piece lined with two wool at any crafting grid. Wearing enough of
 * your own lined pieces keeps Umbral Form's mob-facing unseen state while you walk, then sprint, then jump; the
 * invisibility itself stays sneak-only, so players always see you move.
 */
public final class FeltLining extends PairAbility<FeltLining.Config> {
  static final Id RECIPE = Id.adapt("crafting-felt-lining");
  static final DataKey<UUID> LINED_BY = DataKey.adapt("felt_lined_by", DataCodecs.UUID_STRING);
  private static final DataKey<String> LORE = DataKey.adapt("felt_lining_lore", DataCodecs.STRING);
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final long MEMORY_MILLIS = 100L;
  private static final Set<Id> WOOLS = Stream.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
      "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
      .map((String color) -> Id.minecraft(color + "_wool")).collect(Collectors.toUnmodifiableSet());

  private final Map<UUID, Long> brokenUntil = playerState();
  private final Map<UUID, Long> wisped = playerState();
  private final Map<UUID, Memory> remembered = playerState();
  private final List<Subscription> hooks = new ArrayList<>();

  /** Whether a player kept the unseen state at a moment, held briefly so one scan of many mobs asks once. */
  private record Memory(long at, int posture, boolean keeps) {
  }

  public FeltLining(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("light_gray_wool"));
    requires(UmbralForm.ID);
    setInterval(1000L);
    ItemRef shown = AdaptApi.platform().host().items().create(Id.minecraft("leather_chestplate"), 1);
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(new Ingredient.AnyOf(ItemVariants.present(ItemVariants.ARMOR)),
        new Ingredient.AnyOf(WOOLS), new Ingredient.AnyOf(WOOLS)), shown));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().piecesByLevel, level)), 1);
    statLore(v, Text.key(PairMessages.signatureKey(getSlot()) + ".postures" + byLevel(getConfig().posturesByLevel, level))
        .resolve(), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(UmbralForm.contributePosture(getId(), this::keeps));
    hooks.add(StealthCore.concealment(getId(), this::concealed));
    hooks.add(StealthCore.contributeSeen(getId(), (PlayerRef player, LivingRef observer) ->
        observer instanceof PlayerRef viewer && keepsNow(player) && playerSees(viewer, player)));
    hooks.add(StealthCore.blindTo((PlayerRef player, LivingRef observer) ->
        observer instanceof PlayerRef viewer && keepsNow(player) && !playerSees(viewer, player)));
  }

  @Override
  public void unregister() {
    hooks.forEach(Subscription::cancel);
    hooks.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = learner.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> prime(player));
      }
    }
  }

  /** Opens Umbral Form's watch for a lined player who never sneaked, since its pulse only runs for players it knows. */
  private void prime(PlayerRef player) {
    if (!player.isOnline()) {
      return;
    }
    int level = getActiveLevel(player);
    UmbralForm umbral = umbral();
    if (level > 0 && umbral != null && lined(player) >= byLevel(getConfig().piecesByLevel, level)) {
      umbral.addArmor(player, 0D);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    ItemRef lined = getActiveLevel(e.player()) > 0 ? line(e.player(), e.matrix()) : null;
    e.setResult(lined == null ? AdaptApi.platform().host().items().empty() : lined);
  }

  @Handle(priority = EventPriority.HIGHEST)
  @ReceiveCancelledEvents
  public void on(CraftItemEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || line(player, e.matrix()) == null) {
      e.setCancelled(true);
      return;
    }
    e.setCancelled(false);
    if (!fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent craft = context(CraftItemEvent.class);
    ItemRef lined = craft == null ? null : line(use.player(), craft.matrix());
    if (lined == null) {
      return Outcome.MISSED;
    }
    craft.setCurrentItem(lined);
    play(use.player(), "line", use.player().location());
    return Outcome.QUIET;
  }

  /** The grid's one armor piece with its lining, or null when the grid holds anything but one piece and two wool. */
  private @Nullable ItemRef line(PlayerRef crafter, List<ItemRef> matrix) {
    ItemRef piece = null;
    int wool = 0;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (WOOLS.contains(cell.type())) {
        wool++;
      } else if (piece == null && Armor.is(cell)) {
        piece = cell;
      } else {
        return null;
      }
    }
    if (piece == null || wool != 2 || piece.amount() != 1 || piece.data().get(LINED_BY) != null) {
      return null;
    }
    ItemRef lined = piece.copyWithAmount(1);
    lined.data().set(LINED_BY, crafter.uuid());
    ItemVariants.apply(lined, ItemVariants.FELT_LINING);
    SwordBladeLore.replace(lined, LORE, null,
        TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".mark").resolve());
    return lined;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob)
        || player.isSneaking() || e.reason() == EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY
        || LoseTarget.seesThrough(mob) || !unseen(player)) {
      return;
    }
    e.setCancelled(true);
    if (mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      LoseTarget.dropOwned(mob);
    }
  }

  /** Taking a hit or striking a creature ends the unseen state for a moment, as it ends Umbral Form's veil. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damage() > 0D) {
      broken(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && !StealthCore.isQuietHit(player.uuid(), e.entity().uuid())) {
      broken(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedBlock() || e.isCancelled() || player.isSneaking() || !unseen(player)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long last = wisped.get(player.uuid());
    if (last == null || now - last >= getConfig().wispIntervalMillis) {
      wisped.put(player.uuid(), now);
      play(player, "walk", e.to());
    }
  }

  private void broken(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      brokenUntil.put(player.uuid(), AdaptApi.clock().millis() + getConfig().breakMillis);
      remembered.remove(player.uuid());
    }
  }

  /** Whether Umbral Form holds the player unseen on their feet now, for the mob-facing checks. */
  private boolean unseen(PlayerRef player) {
    UmbralForm umbral = umbral();
    return umbral != null && keepsNow(player) && umbral.cloaked(player);
  }

  private boolean keeps(PlayerRef player, UmbralForm.Posture posture) {
    return keepsAt(player, posture.ordinal());
  }

  private boolean keepsNow(PlayerRef player) {
    if (player.isSneaking()) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    int posture = current(player).ordinal();
    Memory last = remembered.get(player.uuid());
    if (last != null && last.posture() == posture && now - last.at() < MEMORY_MILLIS) {
      return last.keeps();
    }
    boolean keeps = keepsAt(player, posture);
    remembered.put(player.uuid(), new Memory(now, posture, keeps));
    return keeps;
  }

  private boolean keepsAt(PlayerRef player, int posture) {
    int level = getActiveLevel(player);
    Long until = brokenUntil.get(player.uuid());
    if (level <= 0 || posture >= byLevel(getConfig().posturesByLevel, level)
        || (until != null && until > AdaptApi.clock().millis())) {
      return false;
    }
    return lined(player) >= byLevel(getConfig().piecesByLevel, level);
  }

  private StealthCore.@Nullable Conceal concealed(PlayerRef player) {
    return keepsNow(player) ? new StealthCore.Conceal(true, true, 1D, 0D, true) : null;
  }

  private static UmbralForm.Posture current(PlayerRef player) {
    return player.isSprinting() ? UmbralForm.Posture.SPRINT : !player.isOnGround() ? UmbralForm.Posture.JUMP
        : UmbralForm.Posture.WALK;
  }

  /** Whether {@code viewer} counts as seeing {@code player}: near, inside their view cone, with a clear line. */
  private boolean playerSees(PlayerRef viewer, PlayerRef player) {
    if (!viewer.location().sameWorld(player.location())) {
      return false;
    }
    Config config = getConfig();
    Vec3 toPlayer = player.eyeLocation().position().subtract(viewer.eyeLocation().position());
    double distance = toPlayer.length();
    if (distance > config.playerSightRange) {
      return false;
    }
    if (distance > 1.0E-4D
        && viewer.eyeLocation().direction().normalize().dot(toPlayer.normalize()) < Math.cos(Math.toRadians(config.playerSightHalfAngle))) {
      return false;
    }
    return viewer.hasLineOfSight(player);
  }

  /** How many of the armor pieces the player wears carry their own lining. */
  int lined(PlayerRef player) {
    int pieces = 0;
    for (EquipmentSlot slot : WORN) {
      ItemRef worn = player.inventory().armor(slot);
      pieces += worn != null && !worn.isEmpty() && player.uuid().equals(worn.data().get(LINED_BY)) ? 1 : 0;
    }
    return pieces;
  }

  private void play(PlayerRef player, String kind, Loc at) {
    Rgb wool = SkillMaterial.STEALTH_WOOL;
    cue(at, new FxCue(CraftingPairCues.FELT_LINING, FxArgs.builder().text("kind", kind).color("wool", wool).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          if ("line".equals(kind)) {
            fx.particle(Particles.CLOUD, 4, 0D, 1D, 0D, 0.25D, 0.01D).sound(Sounds.BLOCK_WOOL_PLACE, 0.6F, 1.1F);
          } else {
            fx.particle(Particles.CLOUD, 2, 0D, 0.1D, 0D, 0.1D, 0.005D).sound(Sounds.BLOCK_WOOL_STEP, 0.15F, 0.7F);
          }
        });
  }

  private @Nullable UmbralForm umbral() {
    return owned(UmbralForm.ID, UmbralForm.class);
  }

  @ConfigDescription("Armor lined with wool keeps you unseen to mobs while you walk, sprint and jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Own lined pieces worn that keep you unseen at levels 1, 2 and 3.", impact = "Lower values need less of a set.")
    int[] piecesByLevel = {4, 3, 2};
    @ConfigDoc(value = "How many of walking, sprinting and jumping keep you unseen at levels 1, 2 and 3.", impact = "Higher values unlock more ways to move unseen.")
    int[] posturesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks within which another player can see you.", impact = "Higher values let players farther away end the unseen state.")
    double playerSightRange = 24D;
    @ConfigDoc(value = "Degrees either side of a player's look inside which they see you.", impact = "Higher values widen the cone that ends the unseen state.")
    double playerSightHalfAngle = 70D;
    @ConfigDoc(value = "Milliseconds the unseen state stays off after you strike or take a hit.", impact = "Higher values punish fighting longer.")
    long breakMillis = 1_500L;
    @ConfigDoc(value = "Milliseconds between the wisps at your boots while you move unseen.", impact = "Higher values draw the wisp less often.")
    long wispIntervalMillis = 900L;
  }
}
