package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Axes leading Pickaxe, first ability: a Ground Smash on stone cracks the floor around you into your inventory, ore
 * smelted as Autosmelt does, and every block broken adds damage to the launch. The block under your feet stays.
 */
public final class FloorBreaker extends PairAbility<FloorBreaker.Config> {
  private static final Set<String> STONE = Set.of("stone", "cobblestone", "deepslate", "cobbled_deepslate", "tuff",
      "andesite", "diorite", "granite", "calcite", "blackstone", "basalt", "netherrack");
  private final SmashLanding landing = new SmashLanding(this);

  public FloorBreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
    AxesKit.extendAxe(this, (PlayerRef player, ItemRef item) -> ItemKinds.isPickaxe(item) && getActiveLevel(player) > 0);
  }

  @Override
  public void unregister() {
    AxesKit.removeAxeExtension(this);
    landing.close();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerBlockByLevel, level), 2), 2);
    statLore(v, Format.pc(byLevel(getConfig().pickShare, level), 0), 3);
  }

  /** Scale the charged portion of a pick strike. Shield breaking still requires a real axe. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent hit) {
    Adaptation.MeleeContext attack = resolveMeleeContext(hit, ItemKinds::isPickaxe);
    if (attack == null || hit.damage() <= 0D) {
      return;
    }
    Id tool = attack.attacker().inventory().mainHand().type();
    if (!tool.isMinecraft()) {
      return;
    }
    double base = switch (tool.path()) {
      case "wooden_pickaxe", "golden_pickaxe" -> 2D;
      case "stone_pickaxe" -> 3D;
      case "copper_pickaxe", "iron_pickaxe" -> 4D;
      case "diamond_pickaxe" -> 5D;
      case "netherite_pickaxe" -> 6D;
      default -> 0D;
    };
    if (base == 0D) {
      return;
    }
    double speed = switch (tool.path()) {
      case "wooden_pickaxe", "stone_pickaxe" -> 0.8D;
      case "copper_pickaxe", "iron_pickaxe" -> 0.9D;
      default -> 1D;
    };
    Id axe = Id.minecraft(tool.path().replace("_pickaxe", "_axe"));
    double full = AxeThrow.meleeBaseDamage(axe) * speed / 1.2D * byLevel(getConfig().pickShare, attack.level());
    hit.setDamage(hit.damage() + Math.max(0D, full - base) * Math.min(1D, hit.damage() / base));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash == null) {
      return;
    }
    BlockRef floor = player.world().blockAt(player.location().add(0D, -0.5D, 0D));
    if (!rock(floor) || !fire(player, null, player.location(), false, smash)) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    SmashLanding.Smash smash = context(SmashLanding.Smash.class);
    if (smash == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef under = player.world().blockAt(player.location().add(0D, -0.5D, 0D));
    Id axe = player.inventory().mainHand().type();
    int radius = byLevel(getConfig().radiusByLevel, use.level());
    if (BreakWavePort.current().available()) {
      List<BlockRef> ring = new ArrayList<>();
      for (int x = -radius; x <= radius; x++) {
        for (int z = -radius; z <= radius; z++) {
          BlockRef block = under.relative(x, 0, z);
          if ((x != 0 || z != 0) && rock(block) && canBlockBreak(player, block.location())) {
            ring.add(block);
          }
        }
      }
      ring.sort(Comparator.comparingInt((BlockRef block) -> Math.abs(block.x() - under.x()) + Math.abs(block.z() - under.z())));
      double extra = Math.min(getConfig().maxExtraDamage, ring.size() * byLevel(getConfig().damagePerBlockByLevel, use.level()));
      if (AxeFidelity.wave(player, ring, AxeFidelity.shockTicks(radius) + 2,
          (BlockRef block) -> Quarrying.quarry(player, block, axe), null)) {
        landing.smash(player, use.center(), smash.harder(extra));
        return Outcome.INSTANT;
      }
    }
    int broken = 0;
    for (int x = -radius; x <= radius; x++) {
      for (int z = -radius; z <= radius; z++) {
        BlockRef block = under.relative(x, 0, z);
        if ((x != 0 || z != 0) && rock(block) && canBlockBreak(player, block.location())
            && Quarrying.quarry(player, block, axe)) {
          broken++;
        }
      }
    }
    double extra = Math.min(getConfig().maxExtraDamage, broken * byLevel(getConfig().damagePerBlockByLevel, use.level()));
    landing.smash(player, use.center(), smash.harder(extra));
    return Outcome.INSTANT;
  }

  static boolean rock(BlockRef block) {
    Id type = block.type();
    return type.isMinecraft() && (STONE.contains(type.path()) || ItemKinds.isOre(block.state()));
  }

  @ConfigDescription("A Ground Smash on stone cracks the floor around you into your inventory and hits harder per block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of floor cracked around you at levels 1, 2 and 3.", impact = "Higher values break wider floors.")
    int[] radiusByLevel = {1, 1, 2};
    @ConfigDoc(value = "Damage added to the smash per block broken at levels 1, 2 and 3.", impact = "Higher values reward rocky ground.")
    double[] damagePerBlockByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most damage the broken floor may add.", impact = "Higher values let wide floors hit very hard.")
    double maxExtraDamage = 8D;
    @ConfigDoc(value = "Pickaxe share of the equivalent axe's sustained damage.", impact = "Higher values strengthen pickaxe combat.")
    double[] pickShare = {0.85D, 0.9D, 0.95D};
  }
}
