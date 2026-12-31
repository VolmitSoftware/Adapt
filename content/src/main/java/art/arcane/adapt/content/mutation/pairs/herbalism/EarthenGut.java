package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Excavation, first ability: natural soft ground dug with a shovel banks loam, and once food sits at
 * Iron Stomach's floor the bank keeps paying Iron Stomach's share of hits from mobs and the world. Never hits from
 * players: the hunger shield does not ask its cost hooks about those.
 */
public final class EarthenGut extends PairAbility<EarthenGut.Config> implements HerbalismHungerShield.CostHook {
  static final String CUE = "earthen_gut";
  static final int PHASE_BANK = 0;
  static final int PHASE_PAY = 1;
  private final MutationStore.PlayerSlot<Integer> loam = MutationStore.player(this, "loam", DataCodecs.INT, 8);
  private Subscription cost = Subscription.NONE;

  public EarthenGut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
    requires(IronStomach.ID, Landshaper.ID);
  }

  /** The Earthen Gut of {@code reader}'s pair, which Sod Mortar and Rootway spend from. */
  static @Nullable EarthenGut of(PairAbility<?> reader) {
    return owned(Signature.id(new MutationSlot(reader.getSlot().pair(), AbilitySlot.FIRST)), EarthenGut.class);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    cost = HerbalismHungerShield.onCost(this);
  }

  @Override
  public void unregister() {
    cost.cancel();
    cost = Subscription.NONE;
    super.unregister();
  }

  /** Loam banked by {@code player}. */
  public int loam(PlayerRef player) {
    Integer banked = loam.get(player);
    return banked == null ? 0 : Math.max(0, banked);
  }

  /** Takes {@code amount} loam; false and nothing taken when the bank holds less. */
  public boolean spend(PlayerRef player, int amount) {
    int banked = loam(player);
    if (amount <= 0 || banked < amount || !loam.set(player, banked - amount)) {
      return false;
    }
    readout(player);
    return true;
  }

  /** Adds {@code amount} loam up to the player's cap; the loam actually added. */
  public int bank(PlayerRef player, int amount) {
    int level = getActiveLevel(player);
    if (amount <= 0 || level <= 0) {
      return 0;
    }
    int banked = loam(player);
    int next = Math.min(byLevel(getConfig().capByLevel, level), banked + amount);
    if (next <= banked || !loam.set(player, next)) {
      return 0;
    }
    readout(player);
    return next - banked;
  }

  boolean soil(Id type) {
    return type.isMinecraft() && getConfig().soilBlocks.contains(type.path());
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !requirementsMet(player) || ShovelInHand.resolve(player) == null
        || !soil(block.type()) || XpProvenance.isPlayerPlaced(block) || bank(player, 1) <= 0) {
      return;
    }
    HerbalismFidelity.cue(this, block.center(), CUE, FxArgs.builder().integer("phase", PHASE_BANK)
            .id("block", block.type()).vector("belt", player.location().add(0D, getConfig().beltHeight, 0D).position())
            .build(), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.dust(SkillMaterial.EXCAVATION_SOIL, 0.6F), 2, 0D, 0.4D, 0D, 0.15D, 0.01D));
  }

  @Override
  public double pay(PlayerRef player, EntityDamageEvent hit, double unpaid) {
    if (unpaid <= 0D || getActiveLevel(player) <= 0 || loam(player) <= 0) {
      return 0D;
    }
    Payment payment = new Payment(unpaid);
    fire(player, null, player.location(), false, payment);
    return payment.paid;
  }

  @Override
  public Outcome run(BlockUse use) {
    Payment payment = context(Payment.class);
    PlayerRef player = use.player();
    double perLoam = Math.max(1.0E-6D, getConfig().damagePerLoam);
    if (payment == null) {
      return Outcome.MISSED;
    }
    int banked = loam(player);
    int spent = Math.min(banked, (int) Math.ceil(payment.unpaid / perLoam - 1.0E-9D));
    if (spent <= 0 || !spend(player, spent)) {
      return Outcome.MISSED;
    }
    payment.paid = Math.min(payment.unpaid, spent * perLoam);
    addStat(player, "herbalism.earthen-gut.loam-paid", spent);
    HerbalismFidelity.cue(this, player, CUE, FxArgs.builder().integer("phase", PHASE_PAY)
            .number("paid", payment.paid).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.dust(SkillMaterial.EXCAVATION_SOIL, 1F), 8, 0D, 1.2D, 0D, 0.35D, 0.04D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.9F));
    return Outcome.QUIET;
  }

  private void readout(PlayerRef player) {
    int level = Math.max(1, getActiveLevel(player));
    HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + ".hud")
        .with("loam", String.valueOf(loam(player)))
        .with("cap", String.valueOf(byLevel(getConfig().capByLevel, level))));
  }

  /** One hit Iron Stomach could not pay from food; {@link #run} writes what the loam paid. */
  private static final class Payment {
    private final double unpaid;
    private double paid;

    private Payment(double unpaid) {
      this.unpaid = unpaid;
    }
  }

  @ConfigDescription("Natural earth dug with a shovel is banked as loam, which keeps Iron Stomach paying hits after food runs to its floor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most loam the bank holds at levels 1, 2 and 3.", impact = "Higher values keep Iron Stomach going longer without food.")
    int[] capByLevel = {64, 128, 192};
    @ConfigDoc(value = "Damage one loam pays.", impact = "Higher values make the bank last longer.")
    double damagePerLoam = 1D;
    @ConfigDoc(value = "Natural blocks that bank loam when dug with a shovel.", impact = "Adding blocks lets more ground fill the bank.")
    List<String> soilBlocks = new ArrayList<>(List.of("dirt", "grass_block", "coarse_dirt", "podzol", "mycelium",
        "rooted_dirt", "sand", "red_sand", "gravel", "clay", "mud", "muddy_mangrove_roots", "soul_soil", "soul_sand"));
    @ConfigDoc(value = "Height above the feet the banked soil flies to, in blocks.", impact = "Higher values aim the soil higher on the body.")
    double beltHeight = 0.9D;
  }
}
