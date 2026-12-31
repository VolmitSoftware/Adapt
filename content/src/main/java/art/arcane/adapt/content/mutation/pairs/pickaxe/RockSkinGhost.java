package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Stealth, third ability: your Stone Skin stacks fill a Ghost's Armor buffer, so the next hit after
 * a long dig is soaked up by the rock you carry.
 */
public final class RockSkinGhost extends PairAbility<RockSkinGhost.Config> {
  private static final Id GHOST_ARMOR = Id.adapt("stealth/ghost_armor");
  private final Map<UUID, Double> buffers = new ConcurrentHashMap<>();

  public RockSkinGhost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    requires(GHOST_ARMOR, PickaxeSignals.STONE_SKIN);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bufferPerStackByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !PickaxeSignals.boreStone(e.block().type()) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || PickaxeSignals.active(GHOST_ARMOR, player) == null) {
      return;
    }
    int stacks = PickaxeSignals.stoneSkinStacks(player);
    if (stacks > 0) {
      buffers.merge(player.uuid(), stacks * byLevel(getConfig().bufferPerStackByLevel, level), Math::max);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.damage() <= 0D
        || !buffers.containsKey(player.uuid())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    buffers.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    Double buffer = buffers.remove(use.player().uuid());
    if (e == null || buffer == null || buffer <= 0D) {
      return Outcome.MISSED;
    }
    double left = e.damage() - buffer;
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    AxeFidelity.cue(this, use.player(), PickaxesDeclarations.CUE_PLATES_SHATTER, FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.FUNCTIONAL, use.player(),
        () -> fx(use.player().location().add(0, 1, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player())
        .particle(Particles.CLOUD, 8, 0, 0.3D, 0, 0.4D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Stone Skin stacks fill a Ghost's Armor buffer that soaks up the next hit you take.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage soaked per Stone Skin stack at levels 1, 2 and 3.", impact = "Higher values soak bigger hits.")
    double[] bufferPerStackByLevel = {1.5D, 2D, 2.5D};
  }
}
