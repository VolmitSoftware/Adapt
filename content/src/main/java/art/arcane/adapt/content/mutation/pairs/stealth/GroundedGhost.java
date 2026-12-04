package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.stealth.StealthArmorLayer;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Kinetics, third ability: while your Ghost's Armor layer is full you also hold knockback resistance,
 * as Quake Guard braces you after a smash. The brace goes with the layer.
 */
public final class GroundedGhost extends PairAbility<GroundedGhost.Config> {
  private static final String SLOT = "brace";
  private static final Rgb BRACED = new Rgb(111, 168, 220);
  private static final int FULL_PLATES = 10;

  private final Set<UUID> braced = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> nextCheck = new ConcurrentHashMap<>();

  public GroundedGhost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(UmbralForm.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().resistanceByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = System.currentTimeMillis();
    Long next = nextCheck.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextCheck.put(player.uuid(), now + getConfig().checkMillis);
    check(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && braced.contains(player.uuid())) {
      check(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    unbrace(e.player(), 0);
    nextCheck.remove(e.player().uuid());
  }

  private void check(PlayerRef player) {
    UmbralForm umbral = StealthKit.enabled(UmbralForm.ID, UmbralForm.class);
    int umbralLevel = umbral == null ? 0 : umbral.getActiveLevel(player);
    boolean full = umbralLevel > 0 && getActiveLevel(player) > 0
        && StealthKit.ghostArmor(player) >= umbral.getMaxArmor(umbralLevel) - 1.0E-3D;
    if (!full) {
      unbrace(player, umbral == null || umbralLevel <= 0 ? 0
          : StealthArmorLayer.plates(StealthKit.ghostArmor(player), umbral.getMaxArmor(umbralLevel)));
    } else if (!braced.contains(player.uuid())) {
      fire(player, null, player.location(), false);
    }
  }

  private void unbrace(PlayerRef player, int plates) {
    if (braced.remove(player.uuid())) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE);
      if (plates > 0 && LayerPort.current().showing(player, AdaptIds.Layers.STEALTH_GHOST_PLATES)) {
        UnarmedFx.layer(player, AdaptIds.Layers.STEALTH_GHOST_PLATES, plates, null, 0, null);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    AdaptAttributeService.get().apply(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE,
        byLevel(getConfig().resistanceByLevel, use.level()), AttributeOperation.ADD_VALUE);
    braced.add(player.uuid());
    if (LayerPort.current().showing(player, AdaptIds.Layers.STEALTH_GHOST_PLATES)) {
      UnarmedFx.layer(player, AdaptIds.Layers.STEALTH_GHOST_PLATES, FULL_PLATES, BRACED, 0, null);
    }
    cue(player.location(), FxCue.of(StealthDeclarations.cue("grounded_brace")), FxPriority.TRAIL, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.ring(Particles.CRIT, 0.6D, 8, 0.05D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    braced.clear();
    nextCheck.clear();
    super.unregister();
  }

  @ConfigDescription("A full Ghost's Armor layer also braces you against knockback.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Knockback resistance while the layer is full at levels 1, 2 and 3; 1 stops all knockback.", impact = "Higher values hold you in place.")
    double[] resistanceByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "Time between two checks of the layer, in milliseconds.", impact = "Lower values react faster.")
    long checkMillis = 250L;
  }
}
