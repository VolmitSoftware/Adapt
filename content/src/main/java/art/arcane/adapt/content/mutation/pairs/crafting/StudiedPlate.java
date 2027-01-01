package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Crafting leading Discovery, first ability: armor you made takes less from every species Explorer's Luck has banked
 * damage against, by that bank times a level multiplier, scaled by how many of your own pieces you wear.
 */
public final class StudiedPlate extends PairAbility<StudiedPlate.Config> {
  private static final Id PAGE = Id.minecraft("item.book.page_turn");
  private static final Id CHAIN = Id.minecraft("item.armor.equip_chain");

  /** Per player: when the last cut cue played, so a crowd does not stack them. */
  private final Map<UUID, Long> shown = playerState();

  public StudiedPlate(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(ExplorersLuck.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1) + "x", 1);
    statLore(v, Format.pc(getConfig().maxShare, 0), 2);
  }

  @Override
  public void unregister() {
    shown.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    LivingRef attacker = attacker(e);
    if (attacker == null || getActiveLevel(player) <= 0) {
      return;
    }
    List<ItemRef> pieces = Forging.markedArmor(player);
    double banked = banked(player, attacker);
    if (pieces.isEmpty() || banked <= 0D) {
      return;
    }
    fire(player, attacker, player.location(), false, new Cut(e, attacker, banked, pieces));
  }

  @Override
  public Outcome run(BlockUse use) {
    Cut hit = context(Cut.class);
    if (hit == null || hit.event().isCancelled()) {
      return Outcome.MISSED;
    }
    double before = hit.event().damage();
    double cut = cut(before, hit.banked(), use.level(), hit.pieces().size());
    if (cut <= 0D) {
      return Outcome.MISSED;
    }
    hit.event().setDamage(before - cut);
    play(use.player(), hit.attacker(), hit.pieces(), cut);
    return Outcome.QUIET;
  }

  /** How much of a {@code damage} hit a bank of {@code banked} takes off at {@code level} with {@code pieces} worn. */
  double cut(double damage, double banked, int level, int pieces) {
    if (pieces <= 0 || banked <= 0D || damage <= 0D) {
      return 0D;
    }
    double share = byLevel(getConfig().pieceShare, Math.min(pieces, getConfig().pieceShare.length));
    double cut = banked * byLevel(getConfig().multiplierByLevel, level) * share;
    return Math.max(0D, Math.min(cut, damage * getConfig().maxShare));
  }

  /** The creature behind the hit: the melee attacker or the shooter of a projectile; null for players. */
  private static @Nullable LivingRef attacker(EntityDamageByEntityEvent e) {
    EntityRef source = e.causingEntity();
    if (source instanceof ProjectileRef shot) {
      source = shot.shooter();
    }
    return source instanceof LivingRef living && !(source instanceof PlayerRef) ? living : null;
  }

  private static double banked(PlayerRef player, LivingRef attacker) {
    ExplorersLuck luck = PairAbility.owned(ExplorersLuck.ID, ExplorersLuck.class);
    return luck == null ? 0D : luck.banked(player, attacker.type());
  }

  private void play(PlayerRef player, LivingRef attacker, List<ItemRef> pieces, double cut) {
    long now = AdaptApi.clock().millis();
    Long last = shown.get(player.uuid());
    if (last != null && now - last < getConfig().cueSpacingMillis) {
      return;
    }
    shown.put(player.uuid(), now);
    ItemRef struck = pieces.get((int) Math.floorMod(now / 50L, pieces.size()));
    EquipmentSlot slot = Armor.slotOf(struck);
    double height = height(slot);
    Vec3 toward = attacker.location().position().subtract(player.location().position()).withY(0D);
    Vec3 side = toward.lengthSquared() <= 1.0E-6D ? Vec3.ZERO : toward.normalize().multiply(getConfig().faceOffset);
    Loc at = player.location().add(side.x(), height, side.z());
    FxArgs args = FxArgs.builder().number("cut", cut).vector("direction", side).build();
    cue(at, new FxCue(CraftingPairCues.STUDIED_PLATE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.dustBurst(SkillMaterial.CRAFTING_COLD_IRON, getConfig().fallbackMotes, 0.15D, 0.6F)
            .dustBurst(SkillMaterial.DISCOVERY_BRASS, 2, 0.1D, 0.5F)
            .chord(PAGE, 0.4F, 1.1F, CHAIN, 0.3F, 1.3F));
    GuardFx.packCard(this, at, player, PackLook.EDGE_RING, SkillMaterial.DISCOVERY_BRASS, getConfig().packRingSize,
        Quat.IDENTITY, getConfig().packRingTicks, (PlayerRef viewer) -> true);
  }

  private static double height(@Nullable EquipmentSlot slot) {
    if (slot == null) {
      return 1.2D;
    }
    return switch (slot) {
      case HEAD -> 1.65D;
      case LEGS -> 0.75D;
      case FEET -> 0.2D;
      default -> 1.2D;
    };
  }

  /** A hit the ability may cut: the event, who struck, the bank against them and the marked pieces worn. */
  private record Cut(EntityDamageByEntityEvent event, LivingRef attacker, double banked, List<ItemRef> pieces) {
  }

  @ConfigDescription("Armor you crafted takes less damage from every species you have banked damage against with Explorer's Luck.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times the species' banked damage cut from each hit with four crafted pieces worn, at levels 1, 2 and 3.", impact = "Higher values cut more from studied species.")
    double[] multiplierByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Share of the full cut with one, two, three and four of your crafted pieces worn.", impact = "Higher values reward fewer crafted pieces.")
    double[] pieceShare = {0.25D, 0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most of one hit the cut can take, as a share of the hit.", impact = "Higher values let studied species do almost nothing.")
    double maxShare = 0.6D;
    @ConfigDoc(value = "Shortest time between two cut effects on one player, in milliseconds.", impact = "Higher values draw fewer effects in a crowd.")
    long cueSpacingMillis = 250L;
    @ConfigDoc(value = "How far toward the attacker the effect sits off the body, in blocks.", impact = "Higher values draw it further out.")
    double faceOffset = 0.3D;
    @ConfigDoc(value = "Ink motes in the cut effect on plain clients.", impact = "Higher values draw more motes.")
    int fallbackMotes = 4;
    @ConfigDoc(value = "Size of the pack ring drawn on a cut, in blocks.", impact = "Higher values draw a wider ring.")
    double packRingSize = 0.35D;
    @ConfigDoc(value = "Ticks the pack ring stays.", impact = "Higher values keep the ring longer.")
    int packRingTicks = 6;
  }
}
