package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.BatchRoll;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking leading Crafting, first ability: two shields made at the bench from a shield and iron. A Tower Shield guards
 * a wide arc against creatures but halves your walk while raised; a Buckler lengthens the parry window and parries cost
 * it nothing, but an untimed block lets part of the hit through. Both keep the enchantments, banner and wear of the
 * shield they are made from.
 */
public final class Shieldwright extends ShieldAbility<Shieldwright.Config> {
  public static final Id TOWER_RECIPE = Id.adapt("blocking-crafting-tower-shield");
  public static final Id BUCKLER_RECIPE = Id.adapt("blocking-crafting-buckler");
  static final String TOWER = "tower";
  static final String BUCKLER = "buckler";
  static final String LANG = "mutated.signature.blocking.crafting.first.";
  private static final Id KEY = Id.adapt("blocking/shieldwright");
  private static final String SLOW_SLOT = "tower_slow";
  private static final DataKey<String> KIND = DataKey.adapt("blocking_crafting_shield", DataCodecs.STRING);
  private static final Set<DamageCause> GUARDED = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  private final Map<UUID, Long> parried = playerState();
  private final Set<UUID> slowed = ConcurrentHashMap.newKeySet();
  private final BatchRoll rolls = new BatchRoll((PlayerRef player, ItemRef shield) ->
      getActiveLevel(player) > 0 ? Forging.roll(player, shield, 1D, ThreadLocalRandom.current()::nextDouble) : shield);

  public Shieldwright(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_door"), Hook.BLOCK, Hook.PARRY, Hook.BASH);
    Ingredient iron = Ingredient.of(Id.minecraft("iron_ingot"));
    Ingredient shield = Ingredient.of(BlockingShields.SHIELD);
    ItemRef shown = AdaptApi.platform().host().items().create(BlockingShields.SHIELD, 1);
    registerRecipe(RecipeSpec.shapeless(TOWER_RECIPE, List.of(shield, iron, iron, iron, iron), shown));
    registerRecipe(RecipeSpec.shapeless(BUCKLER_RECIPE, List.of(shield, iron), shown.copy()));
    registerPairItem("tower_shield", () -> made(fresh(), TOWER));
    registerPairItem("buckler", () -> made(fresh(), BUCKLER));
    setInterval(250);
  }

  @Override
  protected void onRuntimeActivated() {
    TemperedAegis.yieldRestore(KEY, (PlayerRef p) -> getActiveLevel(p) > 0 && is(BlockingShields.preferred(p), TOWER));
    BlockingBulwarkBash.scaleCooldown(KEY, (PlayerRef p) ->
        getActiveLevel(p) > 0 && is(BlockingShields.preferred(p), BUCKLER) ? getConfig().bucklerBashScale : 1D);
  }

  @Override
  public void unregister() {
    TemperedAegis.yieldRestore(KEY, null);
    BlockingBulwarkBash.scaleCooldown(KEY, null);
    for (UUID id : List.copyOf(slowed)) {
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p != null) {
        unslow(p);
      }
    }
    slowed.clear();
    super.unregister();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().towerArcByLevel, level), 0) + " / " + Format.f(getConfig().towerPlayerArc, 0), 1);
    statLore(v, Format.pc(getConfig().towerSpeedPenalty, 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().bucklerWindowByLevel, level), 0), 3);
    statLore(v, Format.pc(getConfig().bucklerLeak, 0), 4);
    statLore(v, Format.pc(1D - getConfig().bucklerBashScale, 0), 5);
  }

  /** Whether {@code item} is a shield this ability made as {@code kind}. */
  static boolean is(@Nullable ItemRef item, String kind) {
    return item != null && BlockingShields.isShield(item) && kind.equals(item.data().get(KIND));
  }

  private static ItemRef fresh() {
    return AdaptApi.platform().host().items().create(BlockingShields.SHIELD, 1);
  }

  /**
   * {@code source} remade as {@code kind}, with its enchantments, banner and name. A tower holds twice a plain shield's
   * durability and wears twice as fast, so the share of wear left carries over in both directions.
   */
  ItemRef made(ItemRef source, String kind) {
    ItemRef shield = source.copy();
    shield.setAmount(1);
    boolean wasTower = is(source, TOWER);
    int plainMax = Math.max(1, MaxDurability.of(source) / (wasTower ? getConfig().towerDurabilityScale : 1));
    int plainDamage = source.damage() / (wasTower ? getConfig().towerDurabilityScale : 1);
    boolean tower = TOWER.equals(kind);
    int scale = tower && MaxDurability.perStack() ? getConfig().towerDurabilityScale : 1;
    if (MaxDurability.perStack()) {
      MaxDurability.set(shield, plainMax * scale);
    }
    shield.setDamage(Math.min(plainMax * scale - 1, plainDamage * scale));
    shield.data().set(KIND, kind);
    if (!source.hasDisplayName() || is(source, TOWER) || is(source, BUCKLER)) {
      shield.setDisplayName(TextFormat.WHITE + Text.key("adapt." + LANG + kind).resolve());
    }
    return shield;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    String kind = TOWER_RECIPE.equals(e.recipeKey()) ? TOWER : BUCKLER_RECIPE.equals(e.recipeKey()) ? BUCKLER : null;
    if (kind == null) {
      return;
    }
    ItemRef source = shieldIn(e.matrix());
    e.setResult(source != null && getActiveLevel(e.player()) > 0 ? made(source, kind)
        : AdaptApi.platform().host().items().empty());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void rollBatch(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if ((TOWER_RECIPE.equals(e.recipeKey()) || BUCKLER_RECIPE.equals(e.recipeKey())) && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
      addStat(e.player(), "blocking.shieldwright.shields-made", 1);
    }
  }

  private static @Nullable ItemRef shieldIn(List<ItemRef> matrix) {
    for (ItemRef cell : matrix) {
      if (cell != null && BlockingShields.isShield(cell)) {
        return cell;
      }
    }
    return null;
  }

  /** A tower wears twice as fast for anyone, so it never outlasts the shield it came from; a buckler's parry is free. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    if (!ShieldWear.shieldWear(e)) {
      return;
    }
    if (is(e.item(), TOWER) && MaxDurability.perStack()) {
      e.setDamage(e.damage() * getConfig().towerDurabilityScale);
    } else if (is(e.item(), BUCKLER) && getActiveLevel(e.player()) > 0) {
      Long at = parried.get(e.player().uuid());
      if (at != null && System.currentTimeMillis() - at <= getConfig().parryWearGraceMillis) {
        e.setDamage(0);
      }
    }
  }

  /** A tower shield raised against a creature catches hits from outside vanilla's front half, up to its arc. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void towerArc(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !p.isBlocking() || !GUARDED.contains(e.cause())
        || e.damage() <= 0D || getActiveLevel(p) <= 0) {
      return;
    }
    ItemRef shield = BlockingShields.preferred(p);
    EntityRef source = e.damager();
    if (!is(shield, TOWER) || source == null || p.hasCooldown(shield.type()) || BlockingShields.inFront(p, source)) {
      return;
    }
    LivingRef attacker = BlockingParry.attacker(source);
    double arc = attacker instanceof PlayerRef ? getConfig().towerPlayerArc
        : byLevel(getConfig().towerArcByLevel, getActiveLevel(p));
    if (offAngle(p, source) * 2D > arc) {
      return;
    }
    fire(p, attacker, p.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit == null || hit.isCancelled()) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    hit.setCancelled(true);
    Guard.blockedFromArc(this, p, hit);
    Vec3 toward = hit.damager().location().position().subtract(p.location().position()).withY(0D);
    addStat(p, "blocking.shieldwright.side-blocks", 1);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_SHIELDWRIGHT,
        FxArgs.builder().flag("tower", true).vector("toward", toward.lengthSquared() < 1.0E-6D ? toward : toward.normalize()).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .arc(Particles.dust(SkillMaterial.BLOCKING_SLATE, 1.0F), 0.9D, 7, Math.atan2(-toward.x(), toward.z()), Math.PI / 3D, 1.1D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.25F, 1.4F));
    return Outcome.QUIET;
  }

  /** Degrees between the defender's level facing and the direction to {@code source}. */
  static double offAngle(PlayerRef p, EntityRef source) {
    Vec3 look = p.location().direction().withY(0D);
    Vec3 to = source.location().position().subtract(p.location().position()).withY(0D);
    if (look.lengthSquared() < 1.0E-6D || to.lengthSquared() < 1.0E-6D) {
      return 0D;
    }
    double cos = Math.max(-1D, Math.min(1D, look.normalize().dot(to.normalize())));
    return Math.toDegrees(Math.acos(cos));
  }

  @Override
  protected long parryWindowMillis(PlayerRef defender, EntityDamageByEntityEvent hit) {
    return is(BlockingShields.preferred(defender), BUCKLER)
        ? byLevel(getConfig().bucklerWindowByLevel, getActiveLevel(defender)) : PARRY_WINDOW_MILLIS;
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (!is(BlockingShields.preferred(defender), BUCKLER)) {
      return;
    }
    parried.put(defender.uuid(), System.currentTimeMillis());
    addStat(defender, "blocking.shieldwright.buckler-parries", 1);
    GuardFx.cue(this, defender, BlockingDeclarations.CUE_SHIELDWRIGHT, FxArgs.builder().flag("buckler", true).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
            .ring(Particles.CRIT, 0.5D, 10, 1.15D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.7F));
  }

  /** An untimed block with a buckler lets a share of the hit through, dealt next tick with no source a shield could face. */
  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (!is(BlockingShields.preferred(defender), BUCKLER) || hit.damager() == null) {
      return;
    }
    double leak = hit.damage() * getConfig().bucklerLeak;
    if (leak > 0D) {
      AdaptApi.scheduler().runEntity(defender, () -> {
        if (defender.isValid() && !defender.isDead()) {
          defender.damage(leak, Id.minecraft("generic"));
        }
      }, 1);
    }
  }

  /** A tower bash throws the target twice as far as Bulwark Bash alone. */
  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (!is(BlockingShields.preferred(striker), TOWER) || !canDamageTarget(striker, target)) {
      return;
    }
    Vec3 v = target.velocity();
    double scale = getConfig().towerBashScale;
    target.setVelocity(new Vec3(v.x() * scale, v.y(), v.z() * scale));
  }

  @Override
  protected void onLowered(PlayerRef defender) {
    unslow(defender);
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> pace(p));
      }
    }
  }

  /** Halves the walk while a tower shield is raised; anything else lifts it. */
  void pace(PlayerRef p) {
    if (getActiveLevel(p) > 0 && p.isBlocking() && is(BlockingShields.preferred(p), TOWER)) {
      AdaptAttributeService.get().apply(p, getId().toString(), SLOW_SLOT, Attributes.MOVEMENT_SPEED,
          -getConfig().towerSpeedPenalty, AttributeOperation.ADD_MULTIPLIED_TOTAL);
      slowed.add(p.uuid());
    } else {
      unslow(p);
    }
  }

  private void unslow(PlayerRef p) {
    if (slowed.remove(p.uuid())) {
      AdaptAttributeService.get().remove(p, getId().toString(), SLOW_SLOT, Attributes.MOVEMENT_SPEED);
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    super.onLevelChanged(player, level);
    if (level <= 0) {
      unslow(player);
    }
  }

  @ConfigDescription("Unlocks a Tower Shield and a Buckler recipe: the tower guards a wide arc but slows you while raised, the buckler widens parries but leaks untimed blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arc a raised tower shield guards against creatures at levels 1, 2 and 3, in degrees.", impact = "Higher values leave a smaller blind spot behind you.")
    double[] towerArcByLevel = {270D, 300D, 330D};
    @ConfigDoc(value = "Arc a raised tower shield guards against players, in degrees.", impact = "Higher values make the tower harder to flank in PvP.")
    double towerPlayerArc = 210D;
    @ConfigDoc(value = "Share of walking speed lost while a tower shield is raised.", impact = "Higher values slow tower users more.")
    double towerSpeedPenalty = 0.5D;
    @ConfigDoc(value = "How many times a plain shield's durability a tower shield holds, and how much faster it wears.", impact = "Rarely needs changing; the tower's life stays that of its shield.")
    int towerDurabilityScale = 2;
    @ConfigDoc(value = "How much farther a bash with a tower shield throws the target.", impact = "Higher values knock bashed creatures farther.")
    double towerBashScale = 2D;
    @ConfigDoc(value = "Parry window with a buckler at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make parries far easier to land.")
    long[] bucklerWindowByLevel = {600L, 750L, 900L};
    @ConfigDoc(value = "Share of a hit an untimed buckler block lets through.", impact = "Higher values punish untimed blocks more.")
    double bucklerLeak = 0.4D;
    @ConfigDoc(value = "Bulwark Bash cooldown multiplier with a buckler.", impact = "Lower values make bashes ready sooner.")
    double bucklerBashScale = 0.7D;
    @ConfigDoc(value = "How soon after a buckler parry shield wear counts as that parry's, in milliseconds.", impact = "Rarely needs changing.")
    long parryWearGraceMillis = 100L;
  }
}
