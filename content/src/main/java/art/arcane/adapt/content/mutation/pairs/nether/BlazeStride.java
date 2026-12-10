package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Agility, first ability: while you burn or stand on magma, sprinting runs at Wind Up's top speed at
 * once, and each burn that fire protection turns away plates you with one point of Armor-Up armor.
 */
public final class BlazeStride extends PairAbility<BlazeStride.Config> {
  private static final Id MAGMA_BLOCK = Id.minecraft("magma_block");
  private static final String SPEED_SLOT = "blaze-stride-speed";
  private static final String ARMOR_SLOT = "blaze-stride-armor";
  private final Map<UUID, Plating> plating = new ConcurrentHashMap<>();
  private final Map<UUID, Long> sped = new ConcurrentHashMap<>();

  public BlazeStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().topSpeedBonus, 0), 1);
    statLore(v, byLevel(getConfig().maxArmorByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedPosition() || !player.isSprinting() || player.vehicle() != null || getActiveLevel(player) <= 0
        || !heated(player)) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = sped.get(player.uuid());
    if (last != null && now - last < getConfig().refreshMillis) {
      return;
    }
    sped.put(player.uuid(), now);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SPEED_SLOT, Attributes.MOVEMENT_SPEED,
        getConfig().topSpeedBonus, AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().speedTicks);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() && e.entity() instanceof PlayerRef player && NetherBlazeLeech.isFireDamage(e)
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    plating.remove(e.player().uuid());
    sped.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int cap = byLevel(getConfig().maxArmorByLevel, use.level());
    long now = System.currentTimeMillis();
    Plating plates = plating.computeIfAbsent(player.uuid(), (UUID ignored) -> new Plating());
    if (now > plates.until) {
      plates.armor = 0;
    }
    plates.until = now + getConfig().plateMillis;
    boolean full = plates.armor >= cap;
    if (!full) {
      plates.armor++;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), ARMOR_SLOT, Attributes.ARMOR, plates.armor,
        AttributeOperation.ADD_VALUE, getConfig().plateMillis / 50L);
    if (full) {
      return Outcome.MISSED;
    }
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.BLAZE_HEELS,
        FxArgs.builder().integer("plates", plates.armor).build(), FxPriority.TRAIL, FxKind.FUNCTIONAL, player,
        () -> ElementLooks.flamesRig(this, player.location(), 0.6D, 0.3D + plates.armor * 0.05D, false, 10, FxKind.FUNCTIONAL,
            player));

    return Outcome.INSTANT;
  }

  private static boolean heated(PlayerRef player) {
    return NetherKit.burning(player) || MAGMA_BLOCK.equals(player.world().blockAt(player.location()).relative(0, -1, 0).type());
  }

  private static final class Plating {
    private int armor;
    private long until;
  }

  @ConfigDescription("Burning or on magma you sprint at full Wind Up speed, and turned-away burns plate you with armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed bonus while you sprint hot, as a share of base speed; Wind Up's top bonus at its top level.", impact = "Higher values run faster.")
    double topSpeedBonus = 0.33D;
    @ConfigDoc(value = "How long one speed refresh lasts, in ticks.", impact = "Higher values keep the speed after you cool down.")
    int speedTicks = 30;
    @ConfigDoc(value = "Shortest time between speed refreshes, in milliseconds.", impact = "Lower values follow the heat more closely at a small cost.")
    long refreshMillis = 1000L;
    @ConfigDoc(value = "Most armor plates, at levels 1, 2 and 3.", impact = "Higher values harden you more in long fires.")
    int[] maxArmorByLevel = {2, 4, 6};
    @ConfigDoc(value = "How long plates last after the last burn turned away, in milliseconds.", impact = "Higher values keep armor up longer.")
    long plateMillis = 5000L;
  }
}
