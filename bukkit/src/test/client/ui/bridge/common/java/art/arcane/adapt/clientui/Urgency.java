package art.arcane.adapt.clientui;

/** Thread scheduling for footage capture. The 26.4 layer replaces this file; other targets have no fixed-step capture. */
final class Urgency {
    private Urgency() {
    }

    static Urgency raise() {
        return new Urgency();
    }

    static void raiseWorker() {
    }

    void restore() {
    }
}
