package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.BlockingBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;

/**
 * Pickaxes leading Blocking, third ability: natural ore mined with a pickaxe plates the shield, rarer ore more. Each hit
 * the shield blocks spends a plate: the shield takes no wear, a melee attacker takes thorns damage and a shove, and a
 * blocked arrow drops dead.
 */
public final class OrePlate extends PairAbility<OrePlate.Config> {
  private static final Id THORNS = Id.minecraft("thorns");
  private static final Id IRON_ORE = Id.minecraft("iron_ore");
  private final MutationStore.PlayerSlot<Integer> plates = MutationStore.player(this, "plates", DataCodecs.INT, 8);
  private final Map<UUID, Before> before = playerState();
  private final Map<UUID, Long> spent = playerState();
  private final Map<UUID, Id> lastOre = playerState();
  private final Subscription blocks;

  public OrePlate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
    blocks = MirrorGuard.onBlocked(this::blocked);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
    statLore(v, byLevel(getConfig().thornsByLevel, level), 2);
  }

  /** The shield's durability and the hit's number before anything wore it. */
  private record Before(long dispatch, int damage) {
  }

  /** The plates a player holds. */
  public int plates(PlayerRef player) {
    Integer held = plates.get(player);
    return held == null ? 0 : held;
  }

  /** Plates one broken block is worth, 0 for anything that is not a plated ore. */
  int worth(Id block) {
    String path = block.path();
    if (!path.endsWith("_ore") && !"ancient_debris".equals(path)) {
      return 0;
    }
    Config config = getConfig();
    for (int family = 0; family < config.oreFamilies.length; family++) {
      if (path.contains(config.oreFamilies[family])) {
        return config.platesByFamily[family];
      }
    }
    return 0;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    int worth = worth(e.block().type());
    if (level <= 0 || worth <= 0 || !PickaxeSignals.ownNaturalBreak(e)) {
      return;
    }
    int cap = byLevel(getConfig().capByLevel, level);
    int held = plates(player);
    if (held >= cap || !plates.set(player, Math.min(cap, held + worth))) {
      return;
    }
    lastOre.put(player.uuid(), e.block().type());
    show(player);
  }

  /** The shield durability before the hit, since vanilla and the guards wear it in different places. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && !AbilityDamage.dealing() && getActiveLevel(player) > 0) {
      ItemRef shield = BlockingShields.preferred(player);
      if (BlockingShields.isShield(shield)) {
        before.put(player.uuid(), new Before(e.dispatchId(), shield.damage()));
      }
    }
  }

  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    LivingRef source = BlockingParry.attacker(hit.damager());
    Long last = spent.get(defender.uuid());
    if (source == null || getActiveLevel(defender) <= 0 || plates(defender) <= 0
        || (last != null && last == hit.dispatchId())) {
      return;
    }
    fire(defender, source, defender.location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    int held = plates(player);
    if (hit == null || held <= 0 || !plates.set(player, held - 1)) {
      return Outcome.MISSED;
    }
    spent.put(player.uuid(), hit.dispatchId());
    restoreWear(player, hit);
    Vec3 toward = hit.damager().location().position().subtract(player.location().position()).withY(0D);
    Vec3 direction = toward.lengthSquared() < 1.0E-6D ? player.location().direction() : toward.normalize();
    if (hit.damager() instanceof ProjectileRef arrow) {
      arrow.remove();
    } else if (hit.damager() instanceof LivingRef striker && isMelee(hit.cause()) && canDamageTarget(player, striker)) {
      AbilityDamage.dealAs(striker, byLevel(getConfig().thornsByLevel, use.level()), THORNS, player);
      BlockingBash.impact(striker, player.location(), direction, getConfig().knockbackBlocks / getConfig().blocksPerSpeed,
          getConfig().knockbackLift, 0, 0);
    }
    show(player);
    ring(player, direction);
    return Outcome.QUIET;
  }

  private static boolean isMelee(DamageCause cause) {
    return cause == DamageCause.ENTITY_ATTACK || cause == DamageCause.ENTITY_SWEEP_ATTACK;
  }

  /** Puts the shield back to the durability it had before this hit, a tick later, once every wear has landed. */
  private void restoreWear(PlayerRef player, EntityDamageByEntityEvent hit) {
    Before start = before.get(player.uuid());
    if (start == null || start.dispatch() != hit.dispatchId()) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef shield = BlockingShields.preferred(player);
      if (!BlockingShields.isShield(shield) || shield.damage() <= start.damage()) {
        return;
      }
      shield.setDamage(start.damage());
      if (BlockingShields.isShield(player.inventory().offHand())) {
        player.inventory().setOffHand(shield);
      } else {
        player.inventory().setMainHand(shield);
      }
    }, 1);
  }

  private void show(PlayerRef player) {
    HudStatus.show(player, TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".plates")
        .with("count", plates(player)).resolve());
  }

  /** The anvil ring and a spark of the ore's own rock off the shield face. */
  private void ring(PlayerRef player, Vec3 direction) {
    Id ore = lastOre.getOrDefault(player.uuid(), IRON_ORE);
    BlockStateRef state = AdaptApi.platform().host().items().blockState(ore);
    Vec3 face = direction.multiply(getConfig().faceReach);
    cue(player.location().add(0D, getConfig().faceHeight, 0D), new FxCue(PickaxesDeclarations.CUE_ORE_PLATE,
            FxArgs.builder().id("block", ore).vector("direction", direction).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(state), 5, face.x(), 0D, face.z(), 0.12D, 0.05D));
  }

  @ConfigDescription("Natural ore mined with a pickaxe plates the shield; each plate pays for one blocked hit without wear and hurts the attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ore names a plated ore path contains, matched in order; ancient debris is matched by its whole name.", impact = "Adding an ore here makes it give plates.")
    String[] oreFamilies = {"copper", "iron", "gold", "redstone", "lapis", "coal", "diamond", "emerald", "ancient_debris"};
    @ConfigDoc(value = "Plates each family in the ore list gives per block, in the same order.", impact = "Higher values charge the shield faster.")
    int[] platesByFamily = {1, 1, 1, 1, 1, 1, 3, 3, 5};
    @ConfigDoc(value = "Most plates held at levels 1, 2 and 3.", impact = "Higher values bank more fights from one trip.")
    int[] capByLevel = {12, 20, 32};
    @ConfigDoc(value = "Damage a plated block deals to a melee attacker at levels 1, 2 and 3.", impact = "Higher values punish melee mobs harder.")
    double[] thornsByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks a plated block shoves a melee attacker.", impact = "Higher values push attackers farther away.")
    double knockbackBlocks = 1.5D;
    @ConfigDoc(value = "Blocks of travel per unit of launch speed on level ground.", impact = "Lower values launch attackers faster for the same distance.")
    double blocksPerSpeed = 2.2D;
    @ConfigDoc(value = "Upward speed of the shove.", impact = "Higher values lift attackers off the ground.")
    double knockbackLift = 0.2D;
    @ConfigDoc(value = "Blocks from you to the spark on the shield face.", impact = "Higher values put the spark farther out.")
    double faceReach = 0.6D;
    @ConfigDoc(value = "Blocks above your feet where the spark is anchored.", impact = "Higher values lift the spark toward your head.")
    double faceHeight = 1.1D;
  }
}
