package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedStrike;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Crafting, third ability: Glass Cannon still works in leather armor, at part of its bonus. */
public final class PaddedCannon extends PairAbility<PaddedCannon.Config> {
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
      EquipmentSlot.LEGS, EquipmentSlot.FEET);
  private final Map<UUID, Long> windows = new ConcurrentHashMap<>();

  public PaddedCannon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_chestplate"));
    requires(TitanFists.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().piecesByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !UnarmedKit.bareHanded(player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || bonus(e, player, level) <= 0D) {
      return;
    }
    Long until = windows.get(player.uuid());
    if (until != null && System.currentTimeMillis() < until) {
      e.setDamage(e.damage() + bonus(e, player, level));
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    double bonus = e == null ? 0D : bonus(e, player, use.level());
    if (bonus <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + bonus);
    cue(e.entity().location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("padded_crack")), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> {
        });
    windows.put(player.uuid(), System.currentTimeMillis() + (getConfig().windowTicks * 50L));
    return Outcome.lasting(player, getConfig().windowTicks);
  }

  /** The share of Glass Cannon's bare-skin bonus the player's leather gives back on this hit; 0 when it does not apply. */
  private double bonus(EntityDamageByEntityEvent e, PlayerRef player, int level) {
    TitanFists fists = titan(player);
    int pieces = leather(player);
    if (fists == null || pieces <= 0 || pieces > byLevel(getConfig().piecesByLevel, level)) {
      return 0D;
    }
    int fistsLevel = fists.getActiveLevel(player);
    double fist = UnarmedStrike.fist(e, player);
    double lost = fists.damage(fist, 0D, fistsLevel) - fists.damage(fist, getArmorValue(player), fistsLevel);
    return Math.max(0D, lost) * byLevel(getConfig().shareByLevel, level);
  }

  private static @Nullable TitanFists titan(PlayerRef player) {
    TitanFists fists = PairAbility.owned(TitanFists.ID, TitanFists.class);
    return fists != null && fists.isEnabled() && fists.getActiveLevel(player) > 0 ? fists : null;
  }

  /** Leather pieces worn; -1 when any worn piece is not leather. */
  private static int leather(PlayerRef player) {
    int pieces = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef worn = player.inventory().armor(slot);
      if (worn == null || worn.isEmpty() || !Armor.is(worn)) {
        continue;
      }
      if (!worn.type().path().startsWith("leather_")) {
        return -1;
      }
      pieces++;
    }
    return pieces;
  }

  @ConfigDescription("Glass Cannon still works while you wear leather armor, at part of its bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Glass Cannon's bare-skin bonus kept in leather at levels 1, 2 and 3.", impact = "Higher values hit harder in leather.")
    double[] shareByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Most leather pieces worn that still count at levels 1, 2 and 3.", impact = "Higher values allow a fuller leather set.")
    int[] piecesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks one firing keeps the bonus working before it fires again.", impact = "Higher values play the cue less often.")
    int windowTicks = 100;
  }
}
