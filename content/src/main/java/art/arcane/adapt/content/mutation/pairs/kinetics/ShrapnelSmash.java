package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Kinetics leading Architect, first ability: a landed mace smash on a creature throws one block from your hotbar at
 * each foe around you. The blocks fly out of the crater as item-display projectiles that never place anything, and the
 * farther you fell the harder each one hits, up to a cap.
 */
public final class ShrapnelSmash extends PairAbility<ShrapnelSmash.Config> {
  static final Id CUE = Id.adapt("kinetics/shrapnel");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final int HOTBAR = 9;
  private static final double BLOCK_SPEED = 0.9D;
  private static final double SHIELD_ARC = 0.3D;
  private static final double LIFT = 0.2D;

  public ShrapnelSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flower_pot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().foesByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().baseByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().radius, 0), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, e.target(), p.location(), false, (Double) (double) p.fallDistance());
  }

  /** Spigot posts no smash attempt, so a smash there is read from its mace_smash hit. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AdaptApi.platform().host().family() != PlatformFamily.BUKKIT || !MACE_SMASH.equals(e.damageType())
        || e.damage() <= 0D || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, target, p.location(), false, (Double) Math.max((double) p.fallDistance(), getConfig().smashFall + 1.0E-3D));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    Double fall = context(Double.class);
    if (fall == null || fall <= c.smashFall) {
      return Outcome.MISSED;
    }
    int stock = stock(p);
    List<LivingRef> foes = foes(p, Math.min(byLevel(c.foesByLevel, use.level()), stock));
    if (foes.isEmpty()) {
      return Outcome.MISSED;
    }
    Id type = spend(p, foes.size());
    if (type == null) {
      return Outcome.MISSED;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
    double bonus = c.perBlockFallen * Math.min(fall, c.fallCap);
    double damage = byLevel(c.baseByLevel, use.level()) + bonus;
    Loc from = p.location().add(0D, 1D, 0D);
    boolean first = true;
    for (LivingRef foe : foes) {
      Vec3 aim = foe.location().add(0D, foe.height() * 0.5D, 0D).position().subtract(from.position());
      throwBlock(p, state, from, aim);
      hit(p, foe, aim, foe instanceof PlayerRef ? Math.min(damage, c.playerCap) : damage);
      volley(p, foe, type, state, from, aim, first);
      first = false;
    }
    return Outcome.QUIET;
  }

  /** The creatures around the player the block can reach, nearest first, at most {@code cap}. */
  private List<LivingRef> foes(PlayerRef p, int cap) {
    List<LivingRef> found = new ArrayList<>();
    for (LivingRef foe : KineticsKit.foes(this, p, p.location(), getConfig().radius, KineticsKit.MAX_CREATURES)) {
      if (found.size() < cap && TargetRules.harmable(this, p, foe)) {
        found.add(foe);
      }
    }
    return found;
  }

  private void throwBlock(PlayerRef p, BlockStateRef state, Loc from, Vec3 aim) {
    if (aim.lengthSquared() < 1.0E-6D) {
      return;
    }
    ThrownPort.current().throwBlock(p, state, from, aim.normalize().multiply(BLOCK_SPEED),
        ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK).spin(40D).gravity(0.0D)
            .lifetimeTicks((int) Math.ceil(aim.length() / BLOCK_SPEED) + 1).build());
  }

  /** The block's hit: a shield raised toward the thrower stops it, anything else takes the damage and a short shove. */
  private void hit(PlayerRef p, LivingRef foe, Vec3 aim, double damage) {
    if (foe instanceof PlayerRef target && target.isBlocking() && facing(target, aim)) {
      return;
    }
    foe.damage(damage, p);
    if (foe instanceof PlayerRef || TargetRules.movable(p, foe)) {
      Vec3 away = aim.withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.UP : away.normalize().multiply(getConfig().knockback).add(0D, LIFT, 0D);
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (foe.isValid() && !foe.isDead()) {
          foe.setVelocity(foe.velocity().add(push));
        }
      });
    }
  }

  /** Whether {@code target}'s look points back along the block's flight, toward the thrower. */
  private static boolean facing(PlayerRef target, Vec3 aim) {
    Vec3 look = Vec3.fromRotation(target.location().yaw(), 0F);
    Vec3 back = aim.withY(0D).multiply(-1D);
    return back.lengthSquared() > 1.0E-6D && look.dot(back.normalize()) > SHIELD_ARC;
  }

  private void volley(PlayerRef p, LivingRef foe, Id type, BlockStateRef state, Loc from, Vec3 aim, boolean first) {
    Loc mid = foe.location().add(0D, foe.height() * 0.5D, 0D);
    cue(mid, new FxCue(CUE, KineticsKit.args(this).id("block", type).vector("direction", aim)
        .number("distance", aim.length()).flag("first", first).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          fx.line(Particles.blockCrack(state), -aim.x(), -aim.y(), -aim.z(), 8)
              .particle(Particles.blockCrack(state), 10, 0D, 0D, 0D, 0.3D, 0.1D);
          if (first) {
            fx.sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 1.1F);
          }
        });
  }

  /** The block count the hotbar can pay across every allowed stack. */
  private int stock(PlayerRef p) {
    Set<Id> allowed = allowed();
    int total = 0;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef stack = p.inventory().item(slot);
      if (stack != null && !stack.isEmpty() && allowed.contains(stack.type())) {
        total += stack.amount();
      }
    }
    return total;
  }

  /** Takes one block per foe from the hotbar, first allowed stack first; the type of the first block taken. */
  private Id spend(PlayerRef p, int count) {
    Set<Id> allowed = allowed();
    Id first = null;
    int left = count;
    for (int slot = 0; slot < HOTBAR && left > 0; slot++) {
      ItemRef stack = p.inventory().item(slot);
      if (stack == null || stack.isEmpty() || !allowed.contains(stack.type())) {
        continue;
      }
      int taken = Math.min(left, stack.amount());
      first = first == null ? stack.type() : first;
      if (stack.amount() - taken > 0) {
        p.inventory().setItem(slot, stack.copyWithAmount(stack.amount() - taken));
      } else {
        p.inventory().clear(slot);
      }
      left -= taken;
    }
    return left == 0 ? first : null;
  }

  private Set<Id> allowed() {
    Set<Id> ids = new HashSet<>();
    for (String name : getConfig().blockList) {
      Id id = Id.tryParse(name);
      if (id != null) {
        ids.add(id);
      }
    }
    return ids;
  }

  @ConfigDescription("A landed mace smash throws one block from your hotbar at each creature around you; the farther you fell, the harder each hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most foes hit, one block each, at levels 1, 2 and 3.", impact = "Higher values hit bigger crowds and spend more blocks.")
    int[] foesByLevel = {3, 5, 8};
    @ConfigDoc(value = "Damage each block deals at levels 1, 2 and 3, before the fall adds to it.", impact = "Higher values make every block hurt more.")
    double[] baseByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Extra damage per block of fall.", impact = "Higher values make high smashes hit harder.")
    double perBlockFallen = 0.5D;
    @ConfigDoc(value = "Most blocks of fall that add damage.", impact = "Higher values let tower drops add more.")
    double fallCap = 8D;
    @ConfigDoc(value = "Most damage one block deals to a player.", impact = "Higher values make the volley deadlier in PvP.")
    double playerCap = 4D;
    @ConfigDoc(value = "Reach of the volley around you, in blocks.", impact = "Higher values hit foes farther away.")
    double radius = 8D;
    @ConfigDoc(value = "Fall distance a smash needs before it throws, in blocks.", impact = "Higher values need a longer fall.")
    double smashFall = 1.5D;
    @ConfigDoc(value = "Horizontal shove each block gives, in blocks per tick.", impact = "Higher values knock foes back farther.")
    double knockback = 0.4D;
    @ConfigDoc(value = "Block items the hotbar may spend, as ids.", impact = "Add full solid blocks to spend them too.")
    List<String> blockList = new ArrayList<>(List.of("minecraft:stone", "minecraft:cobblestone", "minecraft:deepslate",
        "minecraft:cobbled_deepslate", "minecraft:dirt", "minecraft:coarse_dirt", "minecraft:andesite", "minecraft:diorite",
        "minecraft:granite", "minecraft:tuff", "minecraft:netherrack", "minecraft:blackstone", "minecraft:sandstone",
        "minecraft:bricks", "minecraft:stone_bricks", "minecraft:deepslate_bricks", "minecraft:mud_bricks",
        "minecraft:nether_bricks", "minecraft:oak_planks", "minecraft:spruce_planks", "minecraft:birch_planks",
        "minecraft:jungle_planks", "minecraft:acacia_planks", "minecraft:dark_oak_planks", "minecraft:mangrove_planks",
        "minecraft:cherry_planks", "minecraft:bamboo_planks", "minecraft:crimson_planks", "minecraft:warped_planks",
        "minecraft:pale_oak_planks"));
  }
}
