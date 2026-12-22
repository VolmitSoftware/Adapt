package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.KelpGarden;

import java.util.function.Function;

/** The abilities of the mutations Seaborne leads. */
public final class SeabornePairs {
  private SeabornePairs() {
  }

  public static void register(ContentRegistrar registrar) {
    pair(registrar, "agility", StormDash::new, JavelinRun::new, SkyCurrent::new);
    pair(registrar, "architect", Floodgate::new, MasonsTrident::new, PierDriver::new);
    pair(registrar, "axes", BreachingTrident::new, TimberTide::new, StormHatchet::new);
    pair(registrar, "blocking", TridentGuard::new, SprayShield::new, LightningRod::new);
    pair(registrar, "brewing", RainDilution::new, TippedTrident::new, Cloudburst::new);
    pair(registrar, "chronos", EchoTrident::new, FrozenBolt::new, UndertowHour::new);
    pair(registrar, "crafting", GuttingTable::new, TideMending::new, SalvagersKit::new);
    pair(registrar, "discovery", SonarTrident::new, TideOfKnowledge::new, TaughtTines::new);
    pair(registrar, "enchanting", DeepTome::new, DrownedSiphon::new, BrineMend::new);
    pair(registrar, "excavation", SeabedBore::new, MuddyWaters::new, TridentSpade::new);
    pair(registrar, "golemancy", StormCharge::new, RiptideMuster::new, BosunsHeave::new);
    pair(registrar, "herbalism", KelpGarden::new, ChummedWater::new, AirPockets::new);
    pair(registrar, "hunter", TridentHarpoon::new, InkEscape::new, BittenLuck::new);
    pair(registrar, "kinetics", JetLance::new, BreachLeap::new, GustTrident::new);
    pair(registrar, "nether", QuenchingTrident::new, LavaJet::new, LavaFishing::new);
    pair(registrar, "pickaxe", DeepLine::new, DeepWaterCore::new, ProspectorsTrident::new);
    pair(registrar, "ranged", SeekingTrident::new, PinningHook::new, RainQuiver::new);
    pair(registrar, "rift", RiftHook::new, PearlTrident::new, EnderCreel::new);
    pair(registrar, "stealth", InkShroud::new, JetDecoy::new, SilentTrident::new);
    pair(registrar, "swords", RiptideCut::new, TidalEdgeWard::new, BleedingTrident::new);
    pair(registrar, "taming", PodLeader::new, StormPack::new, ShipsCat::new);
    pair(registrar, "tragoul", LeechingTrident::new, CursedInk::new, ThunderPyre::new);
    pair(registrar, "unarmed", JetPunch::new, ThunderKnuckle::new, TideMeditation::new);
  }

  private static void pair(ContentRegistrar registrar, String partner,
                           Function<MutationSlot, ? extends Signature<?>> first,
                           Function<MutationSlot, ? extends Signature<?>> second,
                           Function<MutationSlot, ? extends Signature<?>> third) {
    PairAbility.register(registrar, "seaborne", partner, AbilitySlot.FIRST, first);
    PairAbility.register(registrar, "seaborne", partner, AbilitySlot.SECOND, second);
    PairAbility.register(registrar, "seaborne", partner, AbilitySlot.THIRD, third);
  }
}
