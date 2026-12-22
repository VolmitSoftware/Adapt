package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Unarmed leading Crafting, third ability: armor you crafted or smithed counts as no armor for Titan Fists' Glass
 * Cannon, by material tier. Pieces someone else made, or that you did not make, count as armor as usual.
 */
public final class TailoredFit extends PairAbility<TailoredFit.Config> {
  static final Id CUE = UnarmedDeclarations.cue("tailored_fit");
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
      EquipmentSlot.LEGS, EquipmentSlot.FEET);

  /** Player, then the tick their last fitted-armor cue played. */
  private final Map<UUID, Long> shown = playerState();
  private Subscription exempt = Subscription.NONE;

  public TailoredFit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_chestplate"));
    requires(TitanFists.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, String.join(", ", tiers(level)), 1);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    exempt = TitanFists.exemptArmor(this::fits);
  }

  @Override
  public void unregister() {
    exempt.cancel();
    shown.clear();
    super.unregister();
  }

  /** Whether the piece the player wears in {@code slot} is their own work in a tier their level covers. */
  public boolean fits(PlayerRef player, EquipmentSlot slot) {
    int level = getActiveLevel(player);
    if (level <= 0 || !usable() || !requirementsMet(player)) {
      return false;
    }
    ItemRef piece = player.inventory().armor(slot);
    return piece != null && !piece.isEmpty() && Forging.craftedBy(piece, player) && covers(level, piece);
  }

  /** The materials a level covers: its own list and every list below it. */
  List<String> tiers(int level) {
    List<String> covered = new ArrayList<>();
    covered.addAll(getConfig().firstLevelTiers);
    if (level >= 2) {
      covered.addAll(getConfig().secondLevelTiers);
    }
    if (level >= 3) {
      covered.addAll(getConfig().thirdLevelTiers);
    }
    return covered;
  }

  private boolean covers(int level, ItemRef piece) {
    String path = piece.type().path();
    for (String tier : tiers(level)) {
      if (path.startsWith(tier + "_")) {
        return true;
      }
    }
    return false;
  }

  /** A fitted piece going on plays the seam glint. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    PlayerRef player = e.player();
    @Nullable EquipmentSlot slot = Armor.slotOf(e.newItem());
    if (slot == null || !fits(player, slot) || !e.newItem().isSimilar(player.inventory().armor(slot))) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    Long last = shown.get(player.uuid());
    if (last != null && tick - last < getConfig().cueGapTicks) {
      return;
    }
    shown.put(player.uuid(), tick);
    int mask = 0;
    for (int index = 0; index < ARMOR.size(); index++) {
      if (fits(player, ARMOR.get(index))) {
        mask |= 1 << index;
      }
    }
    cue(player.location(), new FxCue(CUE, FxArgs.builder().integer("fitted", mask).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.UNARMED_WARM_WHITE, 0.6F), 4, 0.3D, 0.6D, 0.3D, 0D, 0D)
            .sound(Sounds.ITEM_ARMOR_EQUIP_CHAIN, 0.5F, 1.2F));
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Armor you crafted or smithed yourself counts as no armor for Titan Fists. Higher levels cover heavier armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor materials your own work counts as no armor from the first level.", impact = "Add or remove material names to change what fits.")
    List<String> firstLevelTiers = new ArrayList<>(List.of("leather", "chainmail", "golden"));
    @ConfigDoc(value = "Armor materials added at the second level.", impact = "Add or remove material names to change what fits.")
    List<String> secondLevelTiers = new ArrayList<>(List.of("iron", "copper", "turtle"));
    @ConfigDoc(value = "Armor materials added at the third level.", impact = "Add or remove material names to change what fits.")
    List<String> thirdLevelTiers = new ArrayList<>(List.of("diamond", "netherite"));
    @ConfigDoc(value = "Ticks between two seam glints for one player.", impact = "Higher values play the glint less often.")
    int cueGapTicks = 20;
  }
}
