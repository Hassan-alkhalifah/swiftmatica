package swiftbench;

import java.nio.file.Path;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;

/** Records a Flight Recorder profile between start() and stop(). */
final class Sampler {
    private final Recording recording;

    private Sampler(Recording recording) {
        this.recording = recording;
    }

    static Sampler start(Thread ignored) {
        try {
            Recording r = new Recording(Configuration.getConfiguration("profile"));
            r.start();
            return new Sampler(r);
        } catch (java.io.IOException | java.text.ParseException e) {
            throw new IllegalStateException(e);
        }
    }

    String stop() {
        try {
            recording.dump(Path.of("profile.jfr"));
            recording.close();
            return "profile.jfr written";
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
