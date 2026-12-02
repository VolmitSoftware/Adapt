package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Unarmed, second ability: when Unbreakable Pact stops your pickaxe at 1 durability, your bare hands
 * mine stone near the pickaxe's speed for a while.
 */
public final class LastSwingHands extends PairAbility<LastSwingHands.Config> {
  private static final Id IRON_FISTS = Id.adapt("unarmed/iron_fists");
  private static final String SLOT = "last-swing-hands";
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public LastSwingHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 2);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.pactHeld(e) || PickaxeSignals.active(IRON_FISTS, player) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    Window window = windows.get(player.uuid());
    if (window == null || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    if (window.endsAt() < System.currentTimeMillis()) {
      windows.remove(player.uuid());
      return;
    }
    if (PickaxeSignals.boreStone(e.block().type()) && player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED,
          window.bonus(), AttributeOperation.ADD_MULTIPLIED_BASE, 40L);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    windows.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long duration = byLevel(getConfig().durationMillisByLevel, use.level());
    double bonus = Math.max(0D, (pickaxeSpeed(e.item().type()) - 1D) * byLevel(getConfig().speedShareByLevel, use.level()));
    windows.put(player.uuid(), new Window(System.currentTimeMillis() + duration, bonus));
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_STONE_DUST_ARMS, FxArgs.EMPTY, FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.CRIT, 10, 0, 0.3D, 0, 0.3D, 0.1D)
        .sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.6F, 1.2F));
    return Outcome.lasting(player, (int) (duration / 50L));
  }

  /** The vanilla mining speed of the pickaxe tier, against a bare hand's 1. */
  static double pickaxeSpeed(Id pickaxe) {
    return switch (pickaxe.path()) {
      case "wooden_pickaxe" -> 2D;
      case "stone_pickaxe" -> 4D;
      case "copper_pickaxe" -> 5D;
      case "iron_pickaxe" -> 6D;
      case "diamond_pickaxe" -> 8D;
      case "netherite_pickaxe" -> 9D;
      case "golden_pickaxe" -> 12D;
      default -> 4D;
    };
  }

  record Window(long endsAt, double bonus) {
  }

  @ConfigDescription("When Unbreakable Pact stops your pickaxe, your bare hands mine stone near its speed for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long your hands take over at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the fast hands longer.")
    long[] durationMillisByLevel = {15_000L, 30_000L, 45_000L};
    @ConfigDoc(value = "Share of the pickaxe's speed your hands reach at levels 1, 2 and 3.", impact = "Higher values mine faster bare-handed.")
    double[] speedShareByLevel = {0.5D, 0.75D, 1D};
  }
}
