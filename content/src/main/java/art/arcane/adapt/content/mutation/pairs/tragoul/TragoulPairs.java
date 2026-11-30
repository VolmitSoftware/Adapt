package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.BloodKnuckles;
import art.arcane.adapt.content.mutation.signature.WitherBlood;

/** The abilities of the mutations TragOul leads. */
public final class TragoulPairs {
  private TragoulPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "tragoul", "unarmed", AbilitySlot.FIRST, BloodKnuckles::new);
    PairAbility.register(registrar, "tragoul", "nether", AbilitySlot.FIRST, WitherBlood::new);
    PairAbility.register(registrar, "tragoul", "pickaxe", AbilitySlot.THIRD, CaveIn::new);
    PairAbility.register(registrar, "tragoul", "rift", AbilitySlot.FIRST, VoidRites::new);
    PairAbility.register(registrar, "tragoul", "excavation", AbilitySlot.SECOND, BuriedAlive::new);
    PairAbility.register(registrar, "tragoul", "axes", AbilitySlot.THIRD, DeathSwing::new);
    PairAbility.register(registrar, "tragoul", "stealth", AbilitySlot.FIRST, FalseCorpse::new);
    PairAbility.register(registrar, "tragoul", "kinetics", AbilitySlot.SECOND, CorpseShove::new);
    PairAbility.register(registrar, "tragoul", "axes", AbilitySlot.FIRST, SplinteredBones::new);
    PairAbility.register(registrar, "tragoul", "golemancy", AbilitySlot.SECOND, GolemNova::new);
    PairAbility.register(registrar, "tragoul", "stealth", AbilitySlot.THIRD, GraveShroud::new);
    PairAbility.register(registrar, "tragoul", "herbalism", AbilitySlot.FIRST, FertileDeath::new);
    PairAbility.register(registrar, "tragoul", "excavation", AbilitySlot.FIRST, ShallowGrave::new);
    PairAbility.register(registrar, "tragoul", "crafting", AbilitySlot.FIRST, ScrapLance::new);
    PairAbility.register(registrar, "tragoul", "ranged", AbilitySlot.FIRST, CorpseArcher::new);
    PairAbility.register(registrar, "tragoul", "swords", AbilitySlot.FIRST, BloodLance::new);
    PairAbility.register(registrar, "tragoul", "hunter", AbilitySlot.FIRST, TrackingLance::new);
    PairAbility.register(registrar, "tragoul", "discovery", AbilitySlot.SECOND, StudiedLance::new);
    PairAbility.register(registrar, "tragoul", "unarmed", AbilitySlot.SECOND, FistLances::new);
    PairAbility.register(registrar, "tragoul", "brewing", AbilitySlot.FIRST, PlagueVintner::new);
    PairAbility.register(registrar, "tragoul", "brewing", AbilitySlot.THIRD, GlobeBottling::new);
    PairAbility.register(registrar, "tragoul", "enchanting", AbilitySlot.SECOND, MarrowLapis::new);
    PairAbility.register(registrar, "tragoul", "discovery", AbilitySlot.FIRST, GraveReading::new);
    PairAbility.register(registrar, "tragoul", "blocking", AbilitySlot.FIRST, SpikedRim::new);
    PairAbility.register(registrar, "tragoul", "blocking", AbilitySlot.SECOND, SpreadCounter::new);
    PairAbility.register(registrar, "tragoul", "blocking", AbilitySlot.THIRD, PactUnderShield::new);
    PairAbility.register(registrar, "tragoul", "pickaxe", AbilitySlot.SECOND, StoneThorns::new);
    PairAbility.register(registrar, "tragoul", "brewing", AbilitySlot.SECOND, SharedSickness::new);
    PairAbility.register(registrar, "tragoul", "chronos", AbilitySlot.THIRD, DraggingCurse::new);
    PairAbility.register(registrar, "tragoul", "enchanting", AbilitySlot.FIRST, CursedCommunion::new);
    PairAbility.register(registrar, "tragoul", "ranged", AbilitySlot.THIRD, BarbedReturn::new);
    PairAbility.register(registrar, "tragoul", "agility", AbilitySlot.FIRST, FlightResponse::new);
    PairAbility.register(registrar, "tragoul", "agility", AbilitySlot.THIRD, PainPlating::new);
    PairAbility.register(registrar, "tragoul", "hunter", AbilitySlot.THIRD, MarkedAttacker::new);
    PairAbility.register(registrar, "tragoul", "herbalism", AbilitySlot.THIRD, BriarBlood::new);
    PairAbility.register(registrar, "tragoul", "nether", AbilitySlot.THIRD, FedFlames::new);
    PairAbility.register(registrar, "tragoul", "swords", AbilitySlot.THIRD, SharedWound::new);
    PairAbility.register(registrar, "tragoul", "taming", AbilitySlot.THIRD, PainSharedOut::new);
    PairAbility.register(registrar, "tragoul", "seaborne", AbilitySlot.SECOND, FishBones::new);
    PairAbility.register(registrar, "tragoul", "seaborne", AbilitySlot.THIRD, TidalPain::new);
    PairAbility.register(registrar, "tragoul", "crafting", AbilitySlot.SECOND, BoneBlockMarrow::new);
    PairAbility.register(registrar, "tragoul", "architect", AbilitySlot.FIRST, BoneBulwark::new);
    PairAbility.register(registrar, "tragoul", "architect", AbilitySlot.SECOND, SeepingPain::new);
    PairAbility.register(registrar, "tragoul", "kinetics", AbilitySlot.FIRST, PainBallast::new);
    PairAbility.register(registrar, "tragoul", "rift", AbilitySlot.THIRD, RiftDrained::new);
    PairAbility.register(registrar, "tragoul", "agility", AbilitySlot.SECOND, BleedingPath::new);
    PairAbility.register(registrar, "tragoul", "excavation", AbilitySlot.THIRD, SoulSoilSiphon::new);
    PairAbility.register(registrar, "tragoul", "taming", AbilitySlot.FIRST, SharedSiphon::new);
    PairAbility.register(registrar, "tragoul", "taming", AbilitySlot.SECOND, BoneTreats::new);
    PairAbility.register(registrar, "tragoul", "discovery", AbilitySlot.THIRD, FossilMarrow::new);
    PairAbility.register(registrar, "tragoul", "golemancy", AbilitySlot.FIRST, BloodMortar::new);
    PairAbility.register(registrar, "tragoul", "unarmed", AbilitySlot.THIRD, MarrowJab::new);
    PairAbility.register(registrar, "tragoul", "chronos", AbilitySlot.FIRST, StolenSeconds::new);
    PairAbility.register(registrar, "tragoul", "crafting", AbilitySlot.THIRD, SkullRaised::new);
    PairAbility.register(registrar, "tragoul", "pickaxe", AbilitySlot.FIRST, BoneDiggers::new);
    PairAbility.register(registrar, "tragoul", "seaborne", AbilitySlot.FIRST, DrownedRites::new);
    PairAbility.register(registrar, "tragoul", "architect", AbilitySlot.THIRD, BoneSentinel::new);
    PairAbility.register(registrar, "tragoul", "chronos", AbilitySlot.SECOND, UnendingServant::new);
    PairAbility.register(registrar, "tragoul", "enchanting", AbilitySlot.THIRD, InscribedServant::new);
    PairAbility.register(registrar, "tragoul", "kinetics", AbilitySlot.THIRD, FallingServant::new);
    PairAbility.register(registrar, "tragoul", "ranged", AbilitySlot.SECOND, ServantQuiver::new);
    PairAbility.register(registrar, "tragoul", "rift", AbilitySlot.SECOND, PearlGrave::new);
    PairAbility.register(registrar, "tragoul", "swords", AbilitySlot.SECOND, ArmedServant::new);
    PairAbility.register(registrar, "tragoul", "hunter", AbilitySlot.SECOND, BoneHounds::new);
    PairAbility.register(registrar, "tragoul", "golemancy", AbilitySlot.THIRD, RaisedByIron::new);
    PairAbility.register(registrar, "tragoul", "herbalism", AbilitySlot.SECOND, FieldHands::new);
    PairAbility.register(registrar, "tragoul", "nether", AbilitySlot.SECOND, WitherServants::new);
    PairAbility.register(registrar, "tragoul", "stealth", AbilitySlot.SECOND, QuietServants::new);
    PairAbility.register(registrar, "tragoul", "axes", AbilitySlot.SECOND, HatchetServants::new);
  }
}
