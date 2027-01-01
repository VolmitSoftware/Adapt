package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Crafting, second ability: in a fight, sneak-punching a crafted block you placed unmakes it, and its
 * parts burst across the hostiles around it. The parts are the block's own item, or what Unmaker breaks it into when
 * that gives more, so nothing is made that breaking the block would not return.
 */
public final class BreakdownCharge extends PairAbility<BreakdownCharge.Config> {
  private static final Id AIR = Id.minecraft("air");
  private static final Set<String> THIN = Set.of("_wall", "lantern", "_pane", "_fence", "_bars", "chain");
  private final Map<Id, Boolean> crafted = new ConcurrentHashMap<>();

  public BreakdownCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    crafted.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().baseDamageByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null || !sneaking(player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    if (charge(player, block)) {
      e.setCancelled(true);
    }
  }

  /** A swing at a block past arm's reach, which sends no click. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.isCancelled() || e.animation() != PlayerAnimationEvent.Animation.ARM_SWING || level <= 0 || !sneaking(player)) {
      return;
    }
    BlockRef block = player.targetBlock(byLevel(getConfig().rangeByLevel, level));
    if (block != null && block.center().distance(player.eyeLocation()) > getConfig().handReach) {
      charge(player, block);
    }
  }

  private static boolean sneaking(PlayerRef player) {
    return !BindingRoute.vanilla(player, ArchitectDeclarations.BIND_BREAKDOWN)
        ? BindingRoute.down(player, ArchitectDeclarations.BIND_BREAKDOWN) : player.isSneaking();
  }

  private boolean charge(PlayerRef player, BlockRef block) {
    int level = getActiveLevel(player);
    if (!qualifies(player, block, level) || hostiles(player, block.center(), byLevel(getConfig().radiusByLevel, level)).isEmpty()) {
      return false;
    }
    return fire(player, null, block.center(), false, block);
  }

  /** Whether {@code block} is a crafted block the player placed, in reach, in a fight, and the player may break it. */
  private boolean qualifies(PlayerRef player, BlockRef block, int level) {
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    if (mark == null || !mark.owner().equals(player.uuid()) || !mark.type().equals(block.type())
        || !crafted(block.state()) || block.center().distance(player.eyeLocation()) > byLevel(getConfig().rangeByLevel, level) + 1D
        || !CombatTag.inCombat(player, getConfig().combatWindowMillis)) {
      return false;
    }
    return !Erasing.keeps(block) && !TemporaryBlocks.isHeld(block) && canBlockBreak(player, block.location())
        && ProtectionProbes.attemptBlockBreakProbe(player, block);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    PlayerRef player = use.player();
    if (block == null || !qualifies(player, block, use.level())) {
      return Outcome.MISSED;
    }
    BlockStateRef state = block.state();
    Id type = state.type();
    List<ItemRef> parts = parts(player, state);
    if (parts.isEmpty()) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Loc center = block.center();
    List<LivingRef> struck = hostiles(player, center, radius);
    block.setType(AIR, true);
    if (state.type().equals(block.type())) {
      return Outcome.MISSED;
    }
    for (ItemRef part : parts) {
      block.world().dropItemNaturally(center.position(), part);
    }
    double damage = (byLevel(getConfig().baseDamageByLevel, use.level()) + ArchitectBrickbat.heft(type)) * multiplier(type);
    for (LivingRef mob : struck) {
      burst(player, mob, center, damage);
    }
    addStat(player, "architect.breakdown-charge.bursts", 1);
    long cooldown = cooldownMillis(use.level());
    if (cooldown >= 1_000L) {
      HudStatus.cooldown(player, this, cooldown);
    }
    FxArgs args = FxArgs.builder().id("block", type).number("radius", radius).integer("parts", parts.size()).build();
    cue(center, new FxCue(ArchitectDeclarations.Cues.BREAKDOWN_CHARGE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(state), 14, radius * 0.5D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.7F, 0.6F));
    return Outcome.QUIET;
  }

  private void burst(PlayerRef owner, LivingRef mob, Loc center, double damage) {
    boolean player = mob instanceof PlayerRef;
    double dealt = player ? damage * getConfig().playerShare : damage;
    Vec3 away = mob.location().position().subtract(center.position());
    Vec3 push = new Vec3(away.x(), 0D, away.z());
    Vec3 kick = push.lengthSquared() < 1.0E-6D ? Vec3.ZERO
        : push.normalize().multiply(getConfig().knockbackSpeed).add(0D, getConfig().knockbackLift, 0D);
    AdaptApi.scheduler().runEntity(mob, () -> {
      AbilityDamage.deal(mob, dealt, owner);
      if (!player) {
        mob.setVelocity(mob.velocity().add(kick));
      }
    });
  }

  /** The hostile creatures and hittable players within {@code range} of {@code at} the owner may harm. */
  private List<LivingRef> hostiles(PlayerRef owner, Loc at, double range) {
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), range, range, range)) {
      if (!(entity instanceof LivingRef mob) || mob.isDead() || mob.uuid().equals(owner.uuid())
          || mob.location().distance(at) > range) {
        continue;
      }
      boolean player = mob instanceof PlayerRef;
      if ((player || mob.has(EntityTrait.ENEMY)) && !Mutations.farmed(owner, mob) && TargetRules.harmable(this, owner, mob)) {
        found.add(mob);
      }
    }
    return found;
  }

  /**
   * What the block comes apart into: Unmaker's yield when it gives one, else the block's own item, as breaking it would
   * return. A block Unmaker refuses gives nothing.
   */
  private List<ItemRef> parts(PlayerRef player, BlockStateRef state) {
    ItemOps items = AdaptApi.platform().host().items();
    Id item = state.placementItem();
    if (item == null || item.isAir() || !items.isItem(item) || Unmaker.intercepted(player, items.create(item, 1))) {
      return List.of();
    }
    int held = Erasing.held(state);
    List<ItemRef> unmade = Unmaker.parts(state);
    List<ItemRef> parts = new ArrayList<>();
    if (unmade == null) {
      parts.add(items.create(item, held));
      return parts;
    }
    for (ItemRef part : unmade) {
      parts.add(part.copyWithAmount(Math.min(part.maxStackSize(), part.amount() * held)));
    }
    return parts;
  }

  private double multiplier(Id type) {
    String path = type.path();
    if (path.endsWith("_slab")) {
      return getConfig().slabMultiplier;
    }
    if (path.endsWith("_stairs")) {
      return getConfig().stairsMultiplier;
    }
    for (String thin : THIN) {
      if (path.endsWith(thin)) {
        return getConfig().thinMultiplier;
      }
    }
    return getConfig().blockMultiplier;
  }

  /** Whether the block's item is made at a crafting table or stonecutter, not found in the ground. */
  private boolean crafted(BlockStateRef state) {
    String half = state.property("half");
    if ("upper".equals(half) || "lower".equals(half) || state.property("part") != null) {
      return false;
    }
    return crafted.computeIfAbsent(state.type(), (Id type) -> {
      ItemRef item = AdaptApi.platform().host().items().create(type, 1);
      if (item.isEmpty()) {
        return false;
      }
      for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(item)) {
        if (!Id.ADAPT.equals(recipe.key().namespace()) && recipe.kind() != RecipeView.Kind.OTHER) {
          return true;
        }
      }
      return false;
    });
  }

  @ConfigDescription("Sneak-punch a crafted block you placed in a fight to unmake it into a burst that hits the hostiles near it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest block that can be punched at levels 1, 2 and 3, in blocks.", impact = "Higher values let you set off blocks from farther away.")
    double[] rangeByLevel = {6D, 8D, 12D};
    @ConfigDoc(value = "Blocks around the unmade block the burst reaches at levels 1, 2 and 3.", impact = "Higher values catch more mobs.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Damage the burst deals before the block's weight and shape are added, at levels 1, 2 and 3.", impact = "Higher values make every burst hit harder.")
    double[] baseDamageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Blocks from the eyes within which a punch counts as a click and not a swing at range.", impact = "Keep near the player's reach.")
    double handReach = 4.5D;
    @ConfigDoc(value = "Milliseconds after a hit dealt or taken that still count as a fight.", impact = "Higher values let it fire longer after a fight.")
    long combatWindowMillis = 6_000L;
    @ConfigDoc(value = "Share of the damage a player in the burst takes; players are never knocked back.", impact = "Higher values hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Horizontal speed a struck mob is thrown away at.", impact = "Higher values knock mobs back farther.")
    double knockbackSpeed = 0.5D;
    @ConfigDoc(value = "Upward speed added to the knockback.", impact = "Higher values lift struck mobs off the ground.")
    double knockbackLift = 0.15D;
    @ConfigDoc(value = "Damage multiplier for a slab.", impact = "Higher values make slabs hit harder.")
    double slabMultiplier = 1D;
    @ConfigDoc(value = "Damage multiplier for a full block.", impact = "Higher values make full blocks hit harder.")
    double blockMultiplier = 1.25D;
    @ConfigDoc(value = "Damage multiplier for stairs.", impact = "Higher values make stairs hit harder.")
    double stairsMultiplier = 1.5D;
    @ConfigDoc(value = "Damage multiplier for walls, lanterns, panes, fences, bars and chains.", impact = "Higher values make thin shapes hit harder.")
    double thinMultiplier = 1.75D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
