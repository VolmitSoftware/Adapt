package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Unarmed, third ability: a curse you lift at a grindstone while sneaking stays on your fist, and
 * your next punches turn it on the target: Binding roots it, Vanishing hides it and drops what it was after.
 */
public final class HexPunch extends PairAbility<HexPunch.Config> {
  private static final String ROOT_SLOT = "root";
  private static final Id BINDING = Id.minecraft("binding_curse");
  private static final Id VANISHING = Id.minecraft("vanishing_curse");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  private final Map<UUID, Id> lifting = new ConcurrentHashMap<>();
  private final Map<UUID, Hex> hexed = new ConcurrentHashMap<>();

  public HexPunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().punchesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareResultEvent e) {
    PlayerRef player = e.player();
    if (e.kind() != InventoryKind.GRINDSTONE || getActiveLevel(player) <= 0) {
      return;
    }
    Id curse = null;
    for (ItemRef input : e.inputs()) {
      curse = curse == null ? curseOf(input) : curse;
    }
    if (curse == null) {
      lifting.remove(player.uuid());
    } else {
      lifting.put(player.uuid(), curse);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (e.rawSlot() != 2 || e.viewKind() != InventoryKind.GRINDSTONE || !player.isSneaking() || !lifting.containsKey(player.uuid())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player) || !hexed.containsKey(player.uuid())
        || !player.inventory().mainHand().isEmpty() || !(e.entity() instanceof LivingRef)) {
      return;
    }
    fire(player, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(InventoryClickEvent.class) != null) {
      Id curse = lifting.remove(player.uuid());
      if (curse == null) {
        return Outcome.MISSED;
      }
      hexed.put(player.uuid(), new Hex(curse, byLevel(getConfig().punchesByLevel, use.level())));
      EnchantingCues.layer(player, LayerSpec.of(EnchantingDeclarations.LAYER_HEX_FIST)
          .value(BINDING.equals(curse) ? 1 : 2));
      EnchantingCues.play(this, player.location().add(0, 1D, 0), EnchantingDeclarations.CUE_HEX_LIFT, FxArgs.EMPTY, FxPriority.TRANSITION, player,
          (FxEmitter fx) -> fx
              .particle(Particles.SOUL, 8, 0, 0.3D, 0, 0.3D, 0.02D));
      return Outcome.INSTANT;
    }
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    Hex hex = hexed.get(player.uuid());
    if (e == null || hex == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    if (hex.punches() <= 1) {
      hexed.remove(player.uuid());
      EnchantingCues.hideLayer(player, EnchantingDeclarations.LAYER_HEX_FIST);
    } else {
      hexed.put(player.uuid(), new Hex(hex.curse(), hex.punches() - 1));
    }
    int ticks = byLevel(getConfig().ticksByLevel, use.level());
    if (BINDING.equals(hex.curse()) && EnchantingCues.registered()) {
      AdaptAttributeService.get().applyTimed(target, getId().toString(), ROOT_SLOT, Attributes.MOVEMENT_SPEED, -1D,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    } else if (BINDING.equals(hex.curse())) {
      target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().rootAmplifier));
      target.setVelocity(new Vec3(0D, 0D, 0D));
    } else {
      target.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0));
      if (target instanceof MobRef mob) {
        mob.setTarget(null);
      }
    }
    EnchantingCues.play(this, target.location().add(0, 1D, 0), EnchantingDeclarations.CUE_HEX_STRIKE, FxArgs.EMPTY, FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx
            .particle(Particles.WITCH, 8, 0, 0.4D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lifting.remove(e.player().uuid());
    hexed.remove(e.player().uuid());
  }

  private static @Nullable Id curseOf(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return null;
    }
    for (Id curse : new Id[]{BINDING, VANISHING}) {
      if (item.enchantments().containsKey(curse) || item.storedEnchantments().containsKey(curse)) {
        return curse;
      }
    }
    return null;
  }

  private record Hex(Id curse, int punches) {
  }

  @ConfigDescription("A curse lifted at a grindstone stays on your fist and your next punches turn it on the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hexed punches one lifted curse gives at levels 1, 2 and 3.", impact = "Higher values hex more targets.")
    int[] punchesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Ticks each hex lasts at levels 1, 2 and 3.", impact = "Higher values hold targets longer.")
    int[] ticksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Slowness amplifier Binding roots a target with.", impact = "Higher values hold targets more firmly.")
    int rootAmplifier = 6;
  }
}
