package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Agility, second ability: grinding the enchantments off boots banks them as air dashes, spent by
 * sneaking and swinging in mid air before they fade.
 */
public final class GrindstoneSpring extends PairAbility<GrindstoneSpring.Config> {
  private final Map<UUID, Bank> banks = new ConcurrentHashMap<>();
  private Subscription dashes;

  public GrindstoneSpring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maximumChargesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().fadeMillisByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    EnchantingGrindstones.Pull pull = EnchantingGrindstones.pull(e, level);
    if (pull == null || !ItemKinds.isBoots(pull.source())) {
      return;
    }
    int levels = 0;
    for (Map.Entry<Id, Integer> enchant : pull.source().enchantments().entrySet()) {
      if (!EnchantingCurseCleansing.isCurse(enchant.getKey())) {
        levels += Math.max(1, enchant.getValue());
      }
    }
    int banked = levels;
    if (banked > 0) {
      EnchantingPairKit.afterGrind(player, pull, () -> bank(player, banked, pull.level()));
    }
  }

  private void bank(PlayerRef player, int levels, int level) {
    Bank bank = live(player);
    int charges = Math.min(byLevel(getConfig().maximumChargesByLevel, level), (bank == null ? 0 : bank.charges()) + levels);
    long fade = byLevel(getConfig().fadeMillisByLevel, level);
    banks.put(player.uuid(), new Bank(charges, System.currentTimeMillis() + fade));
    predict(player, level, charges, fade);
    EnchantingCues.play(this, player.eyeLocation(), EnchantingDeclarations.CUE_SPRING_BANK, EnchantingCues.facing(player),
        FxPriority.TRANSITION, player, (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 8, 0, 0, 0, 0.3D, 0.02D)
            .sound(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.6F, 1.4F));
  }

  /**
   * Hands the banked dashes to the predicted dash kernel, which spends them on the client the moment the player swings
   * while sneaking in mid air; the bank shows as pips in the HUD. Does nothing where kernels do not run.
   */
  private void predict(PlayerRef player, int level, int charges, long fadeMillis) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return;
    }
    if (dashes == null) {
      dashes = motion.onAct(EnchantingDeclarations.KERNEL_GRINDSTONE_SPRING, this::dashed);
    }
    motion.grant(player, EnchantingDeclarations.KERNEL_GRINDSTONE_SPRING,
        new MotionTuning(level, Map.of("speed", getConfig().dashSpeed, "lift", getConfig().dashLift)));
    motion.charge(player, EnchantingDeclarations.KERNEL_GRINDSTONE_SPRING, charges, 0);
    showPips(player, charges);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (live(player) == null) {
        motion.revoke(player, EnchantingDeclarations.KERNEL_GRINDSTONE_SPRING);
        showPips(player, 0);
      }
    }, Math.max(1L, fadeMillis / 50L) + 1L);
  }

  private void dashed(PlayerRef player, MotionResult result) {
    Bank bank = live(player);
    if (bank == null) {
      return;
    }
    int left = bank.charges() - Math.max(1, result.chargeSpend());
    if (left <= 0) {
      banks.remove(player.uuid());
      MotionLedger.port().revoke(player, EnchantingDeclarations.KERNEL_GRINDSTONE_SPRING);
    } else {
      banks.put(player.uuid(), new Bank(left, bank.fadesAt()));
    }
    showPips(player, Math.max(0, left));
  }

  private void showPips(PlayerRef player, int charges) {
    if (charges <= 0) {
      HudStatus.clear(player.uuid(), this, HudGlyph.CHARGES);
      return;
    }
    int max = Math.max(charges, byLevel(getConfig().maximumChargesByLevel, Math.max(1, getActiveLevel(player))));
    HudStatus.charges(player.uuid(), this, charges, max);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (MotionLedger.port().available()) {
      return;
    }
    if (e.action() != InteractAction.LEFT_CLICK_AIR || !player.isSneaking() || player.isOnGround()
        || player.isFlying() || live(player) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Bank bank = live(player);
    if (bank == null || context(PlayerInteractEvent.class) == null) {
      return Outcome.MISSED;
    }
    if (bank.charges() <= 1) {
      banks.remove(player.uuid());
    } else {
      banks.put(player.uuid(), new Bank(bank.charges() - 1, bank.fadesAt()));
    }
    Vec3 direction = player.location().direction().withY(0D).normalize();
    player.setVelocity(direction.multiply(getConfig().dashSpeed).withY(getConfig().dashLift));
    EnchantingCues.play(this, player.location(), EnchantingDeclarations.CUE_SPRING_DASH,
        FxArgs.builder().vector("direction", direction).build(), FxPriority.TRANSITION, player, (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 10, 0, 0.2D, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    banks.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    if (dashes != null) {
      dashes.cancel();
      dashes = null;
    }
    super.unregister();
  }

  private Bank live(PlayerRef player) {
    Bank bank = banks.get(player.uuid());
    if (bank != null && bank.fadesAt() <= System.currentTimeMillis()) {
      banks.remove(player.uuid(), bank);
      return null;
    }
    return bank;
  }

  private record Bank(int charges, long fadesAt) {
  }

  @ConfigDescription("Grinding enchanted boots banks their enchantment levels as air dashes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most dashes banked at once at levels 1, 2 and 3.", impact = "Higher values store more dashes.")
    int[] maximumChargesByLevel = {2, 4, 6};
    @ConfigDoc(value = "Milliseconds banked dashes last at levels 1, 2 and 3.", impact = "Higher values keep dashes longer.")
    long[] fadeMillisByLevel = {600_000L, 900_000L, 1_200_000L};
    @ConfigDoc(value = "Horizontal speed of a banked dash.", impact = "Higher values dash farther.")
    double dashSpeed = 1.2D;
    @ConfigDoc(value = "Upward speed of a banked dash.", impact = "Higher values lift you more on a dash.")
    double dashLift = 0.25D;
  }
}
