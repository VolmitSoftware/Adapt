package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.golemancy.BreakerNodeBehavior;
import art.arcane.adapt.content.adaptation.golemancy.BreakerRules;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Enchanting leading Golemancy, second ability: tool books written onto your golem. Breaker golems mine with Fortune or
 * Silk Touch, Guardian and iron golems burn, throw and thorn what they fight, frost golems throw Power snowballs.
 */
public final class GolemTooling extends PairAbility<GolemTooling.Config> {
  private static final Id FORTUNE = Id.minecraft("fortune");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id THORNS = Id.minecraft("thorns");
  private static final Id POWER = Id.minecraft("power");
  private static final Id PUNCH = Id.minecraft("punch");
  private static final Id FLAME = Id.minecraft("flame");
  private static final Set<Id> TOOLS = Set.of(FORTUNE, SILK_TOUCH, FIRE_ASPECT, KNOCKBACK, THORNS, POWER, PUNCH, FLAME);
  private static final DataKey<String> TOOLING = DataKey.adapt("enchanting-golem-tooling", DataCodecs.STRING);
  private static final double TICKS_PER_SECOND = 20D;
  private static final double MIN_DIRECTION = 1.0E-6D;
  private static final int STAGE_INSCRIBE = 0;
  private static final int STAGE_FORTUNE = 1;
  private static final int STAGE_SILK = 2;
  private static final int STAGE_EMBER = 3;

  private Subscription mining = Subscription.NONE;

  public GolemTooling(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().slotsByLevel, level), 1);
    statLore(v, getConfig().levelCost, 2);
    statLore(v, Format.f(getConfig().powerPerLevel, 1), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    mining = BreakerNodeBehavior.contributeTool(getId(), this::miningBonus);
  }

  @Override
  public void unregister() {
    mining.cancel();
    mining = Subscription.NONE;
    super.unregister();
  }

  /** The level of {@code enchant} written on {@code golem}, 0 when the golem is not a bound golem of an online owner. */
  static int level(EntityRef golem, Id enchant) {
    if (golem == null || GolemOwners.owner(golem) == null) {
      return 0;
    }
    return EnchantingPairKit.readLevels(golem.data().get(TOOLING)).getOrDefault(enchant, 0);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || getActiveLevel(player) <= 0 || !GolemOwners.ownedBy(e.clicked(), player)) {
      return;
    }
    ItemRef held = player.inventory().mainHand();
    if (!EnchantingPairKit.isChargeableBook(held) || held.storedEnchantments().keySet().stream().noneMatch(TOOLS::contains)) {
      return;
    }
    fire(player, null, e.clicked().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEntityEvent e = context(PlayerInteractEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    EntityRef golem = e.clicked();
    PlayerRef player = use.player();
    Optional<GolemHandle> handle = GolemancyRuntime.handle(golem);
    if (handle.isEmpty()) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> written = new HashMap<>(EnchantingPairKit.readLevels(golem.data().get(TOOLING)));
    int room = byLevel(getConfig().slotsByLevel, use.level());
    int changed = 0;
    for (Map.Entry<Id, Integer> stored : player.inventory().mainHand().storedEnchantments().entrySet()) {
      Id enchant = stored.getKey();
      int level = Math.max(1, stored.getValue());
      if (!TOOLS.contains(enchant) || !suits(handle.get(), enchant)) {
        continue;
      }
      Id rival = rival(enchant);
      boolean taken = written.containsKey(enchant);
      if (!taken && written.size() - (written.containsKey(rival) ? 1 : 0) >= room) {
        continue;
      }
      if (written.getOrDefault(enchant, 0) < level) {
        written.remove(rival);
        written.put(enchant, level);
        changed++;
      }
    }
    int cost = changed * getConfig().levelCost;
    if (changed <= 0 || player.level() < cost) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    player.giveExpLevels(-cost);
    golem.data().set(TOOLING, EnchantingPairKit.writeLevels(written));
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    cue(golem.location().add(0D, 1D, 0D), golem, player, STAGE_INSCRIBE, written.size(), (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 18, 0, 0.6D, 0, 0.6D, 0.05D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  /** Fortune and Silk Touch for the block a Breaker golem mines, Fortune only on natural blocks that are not crops. */
  BreakerRules.ToolBonus miningBonus(GolemContext context, BlockRef block) {
    MobRef golem = context.golem();
    PlayerRef owner = context.owner();
    if (golem == null || owner == null || getActiveLevel(owner) <= 0 || !GolemOwners.ownedBy(golem, owner)) {
      return BreakerRules.ToolBonus.NONE;
    }
    Map<Id, Integer> written = EnchantingPairKit.readLevels(golem.data().get(TOOLING));
    int silk = written.getOrDefault(SILK_TOUCH, 0);
    int fortune = natural(block) ? written.getOrDefault(FORTUNE, 0) : 0;
    if (silk <= 0 && fortune <= 0) {
      return BreakerRules.ToolBonus.NONE;
    }
    cue(block.center(), golem, owner, silk > 0 ? STAGE_SILK : STAGE_FORTUNE, 0, (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 6, 0, 0.3D, 0, 0.3D, 0.05D));
    return new BreakerRules.ToolBonus(fortune, silk);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    EntityRef source = e.damager() instanceof ProjectileRef shot && shot.shooter() != null ? shot.shooter() : e.damager();
    PlayerRef owner = GolemOwners.owner(source);
    if (owner != null && getActiveLevel(owner) > 0 && TargetRules.harmable(this, owner, victim)) {
      strike(e, source, owner, victim);
    }
    if (GolemOwners.owner(victim) instanceof PlayerRef keeper && getActiveLevel(keeper) > 0 && !RuneLink.sharing()
        && !AbilityDamage.dealing() && e.damager() instanceof LivingRef attacker && !attacker.uuid().equals(keeper.uuid())) {
      thorns(victim, keeper, attacker);
    }
  }

  private void strike(EntityDamageByEntityEvent e, EntityRef golem, PlayerRef owner, LivingRef victim) {
    Config config = getConfig();
    int power = level(golem, POWER);
    if (power > 0) {
      e.setDamage(e.damage() + power * config.powerPerLevel);
    }
    boolean burning = false;
    int fire = level(golem, FIRE_ASPECT) * config.fireSecondsPerLevel + (level(golem, FLAME) > 0 ? config.flameSeconds : 0);
    if (fire > 0 && !victim.fireImmune()) {
      victim.setFireTicks(Math.max(victim.fireTicks(), (int) (fire * TICKS_PER_SECOND)));
      burning = true;
    }
    double blocks = level(golem, KNOCKBACK) * config.knockPerLevel + level(golem, PUNCH) * config.punchPerLevel;
    if (blocks > 0D && !TargetRules.isBoss(victim)) {
      Vec3 away = victim.location().position().subtract(golem.location().position());
      Vec3 level = new Vec3(away.x(), 0D, away.z());
      if (level.lengthSquared() > MIN_DIRECTION) {
        victim.setVelocity(victim.velocity().add(level.normalize().multiply(blocks * config.velocityPerBlock)).add(0D, config.lift, 0D));
      }
    }
    if (burning) {
      cue(victim.location().add(0D, victim.height() * 0.5D, 0D), golem, owner, STAGE_EMBER, 0, (FxEmitter fx) -> fx
          .particle(Particles.FLAME, 6, 0, 0.2D, 0, 0.2D, 0.03D)
          .sound(Sounds.ITEM_FIRECHARGE_USE, 0.4F, 1.4F));
    }
  }

  private void thorns(LivingRef golem, PlayerRef owner, LivingRef attacker) {
    int level = level(golem, THORNS);
    if (level > 0 && attacker.isValid() && !attacker.isDead() && TargetRules.harmable(this, owner, attacker)) {
      AbilityDamage.deal(attacker, level * getConfig().thornsPerLevel, golem);
    }
  }

  private static boolean natural(BlockRef block) {
    return !Mutations.farmed(block) && block.state().property("age") == null;
  }

  private static boolean suits(GolemHandle handle, Id enchant) {
    boolean breaker = handle.state().cores().contains(GolemCoreType.BREAKER);
    boolean guard = handle.state().cores().contains(GolemCoreType.GUARDIAN);
    boolean iron = handle.body() == GolemBody.IRON;
    boolean frost = handle.body() == GolemBody.FROST;
    if (enchant.equals(FORTUNE) || enchant.equals(SILK_TOUCH)) {
      return breaker;
    }
    if (enchant.equals(POWER) || enchant.equals(PUNCH) || enchant.equals(FLAME)) {
      return frost;
    }
    return guard || iron;
  }

  private static Id rival(Id enchant) {
    return enchant.equals(FORTUNE) ? SILK_TOUCH : enchant.equals(SILK_TOUCH) ? FORTUNE : enchant;
  }

  private void cue(Loc at, EntityRef golem, PlayerRef owner, int stage, int count, Consumer<FxEmitter> fallback) {
    FxArgs args = FxArgs.builder().integer("stage", stage).integer("count", count).entity("golem", golem.uuid())
        .number("gyaw", golem.location().yaw()).number("gh", golem.height()).number("gw", golem.width()).build();
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_GOLEM_TOOLING, args, FxPriority.COMBAT, owner, fallback);
  }

  @ConfigDescription("Tool books written onto your golems: Fortune and Silk Touch for Breaker golems, fire, shoves and thorns for fighters, Power for frost golems.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tool inscriptions one golem can hold at levels 1, 2 and 3, apart from Golem Inscription's.", impact = "Higher values let a golem carry more tool books.")
    int[] slotsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Experience levels each tool inscription costs when it is written.", impact = "Higher values make inscribing dearer.")
    int levelCost = 3;
    @ConfigDoc(value = "Damage each Power level adds to a frost golem's snowball.", impact = "Higher values make frost golems hit harder.")
    double powerPerLevel = 1.5D;
    @ConfigDoc(value = "Blocks each Knockback level throws what a golem punches.", impact = "Higher values throw targets farther.")
    double knockPerLevel = 1D;
    @ConfigDoc(value = "Blocks each Punch level throws what a frost golem hits.", impact = "Higher values throw targets farther.")
    double punchPerLevel = 1D;
    @ConfigDoc(value = "Damage each Thorns level deals to whatever hits the golem.", impact = "Higher values hurt attackers more.")
    double thornsPerLevel = 1D;
    @ConfigDoc(value = "Seconds each Fire Aspect level burns what a golem punches.", impact = "Higher values burn longer.")
    int fireSecondsPerLevel = 4;
    @ConfigDoc(value = "Seconds a Flame inscription burns what a frost golem hits.", impact = "Higher values burn longer.")
    int flameSeconds = 5;
    @ConfigDoc(value = "Velocity that moves a target one block, used by Knockback and Punch.", impact = "Higher values make each block of knockback throw farther.")
    double velocityPerBlock = 0.4D;
    @ConfigDoc(value = "Upward velocity added to every shove.", impact = "Higher values lift targets higher.")
    double lift = 0.25D;
  }
}
