package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Discovery, first ability: an Heirloom Edge sword keeps the species it has killed; the first kill of
 * a new one banks extra heirloom damage and a larger Field Notes bonus against that species.
 */
public final class StoriedBlade extends PairAbility<StoriedBlade.Config> {
  static final DataKey<String> SPECIES_KEY = DataKey.adapt("storied_blade_species", DataCodecs.STRING);
  private static final int MAX_SPECIES = 256;

  public StoriedBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(SwordsHeirloomEdge.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || heirloom(killer) == null
        || !killer.inventory().mainHand().data().has(SwordsHeirloomEdge.FLAG_KEY)) {
      return;
    }
    fire(killer, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    PlayerRef player = use.player();
    SwordsHeirloomEdge heirloom = heirloom(player);
    ItemRef hand = player.inventory().mainHand();
    if (e == null || heirloom == null || !hand.data().has(SwordsHeirloomEdge.FLAG_KEY)) {
      return Outcome.MISSED;
    }
    Id species = e.entity().type();
    DataHolder data = hand.data();
    List<String> known = species(data.get(SPECIES_KEY));
    if (known.contains(species.toString()) || known.size() >= MAX_SPECIES) {
      return Outcome.MISSED;
    }
    known.add(species.toString());
    data.set(SPECIES_KEY, String.join(",", known));
    SwordsDeclarations.HEIRLOOM.read(hand)
        .ifPresent((SwordsDeclarations.Heirloom stored) -> SwordsDeclarations.HEIRLOOM.write(hand, stored.withSpecies(known)));

    double multiplier = byLevel(getConfig().multiplierByLevel, use.level());
    int heirloomLevel = heirloom.getActiveLevel(player);
    double bonus = Math.min(heirloom.getBonusCap(heirloomLevel), data.getOrDefault(SwordsHeirloomEdge.BONUS_KEY, 0D)
        + (heirloom.getGrowthPerBank(heirloomLevel) * (multiplier - 1D)));
    data.set(SwordsHeirloomEdge.BONUS_KEY, bonus);
    SwordsHeirloomEdge.applyHeirloomModifier(hand, bonus);
    player.inventory().setMainHand(hand);

    PlayerProfile profile = getPlayer(player);
    if (profile != null && SwordsKit.level(player, DiscoveryFieldNotes.ID) > 0) {
      SpeciesNotes.record(profile, species, getConfig().fieldNotesBonus * (multiplier - 1D), Double.MAX_VALUE);
    }
    cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.STORIED_BLADE, FxArgs.builder().integer("species", known.size()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.ENCHANT, 14, 0.4D, 0.5D, 0.4D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  static List<String> species(@Nullable String stored) {
    return stored == null || stored.isBlank() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(stored.split(",")));
  }

  private static @Nullable SwordsHeirloomEdge heirloom(PlayerRef player) {
    SwordsHeirloomEdge heirloom = PairAbility.owned(SwordsHeirloomEdge.ID, SwordsHeirloomEdge.class);
    return heirloom == null || !heirloom.isEnabled() || heirloom.getActiveLevel(player) <= 0 ? null : heirloom;
  }

  @ConfigDescription("An heirloom sword remembers its kills; each new species banks extra damage and Field Notes bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Size of a new species' heirloom bank and Field Notes bonus, as a multiple of a normal one, at levels 1, 2 and 3.", impact = "Higher values make new species pay more.")
    double[] multiplierByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Field Notes damage bonus one normal kill banks against a species; new species add the multiple above it.", impact = "Higher values add more species damage.")
    double fieldNotesBonus = 0.15D;
  }
}
