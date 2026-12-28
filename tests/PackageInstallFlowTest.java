package com.footprinttour.app;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Desktop regression for the Android "Files still open" install-session failure. */
public final class PackageInstallFlowTest {
    private static int checks = 0;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError("FAILED: " + label);
    }

    private static final class TrackingInput extends ByteArrayInputStream {
        private final List<String> events;
        private boolean closed = false;
        TrackingInput(byte[] data, List<String> events) { super(data); this.events = events; }
        @Override public void close() throws IOException {
            if (!closed) events.add("input-close");
            closed = true;
            super.close();
        }
    }

    private static final class TrackingOutput extends OutputStream {
        private final List<String> events;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final boolean failWrite;
        private boolean closed = false;
        TrackingOutput(List<String> events, boolean failWrite) { this.events = events; this.failWrite = failWrite; }
        @Override public void write(int b) throws IOException {
            if (closed) throw new IOException("write after close");
            bytes.write(b);
        }
        @Override public void write(byte[] b, int off, int len) throws IOException {
            if (closed) throw new IOException("write after close");
            if (failWrite) { bytes.write(b, off, Math.min(len, 7)); throw new IOException("simulated storage failure"); }
            bytes.write(b, off, len);
        }
        @Override public void flush() throws IOException {
            if (closed) throw new IOException("flush after close");
            events.add("flush");
        }
        @Override public void close() {
            if (!closed) events.add("output-close");
            closed = true;
        }
        byte[] data() { return bytes.toByteArray(); }
    }

    private static final class FakeSession implements PackageInstallFlow.WritableSession {
        final List<String> events = new ArrayList<>();
        TrackingOutput output;
        boolean failOpen, failFsync, failCommit, abandoned, committed;
        @Override public OutputStream openWrite(String name, long offset, long length) throws IOException {
            events.add("open");
            check("base.apk".equals(name), "session target is base.apk");
            check(offset == 0L, "session write starts at zero");
            if (failOpen) throw new IOException("simulated open failure");
            output = new TrackingOutput(events, false);
            return output;
        }
        @Override public void fsync(OutputStream out) throws IOException {
            events.add("fsync");
            check(out == output && !output.closed, "fsync runs on the open session stream");
            if (failFsync) throw new IOException("simulated fsync failure");
        }
        @Override public void commit() throws IOException {
            events.add("commit-attempt");
            // This is the exact native-side invariant behind "Files still open".
            if (output == null || !output.closed) throw new IOException("Files still open");
            if (failCommit) throw new IOException("simulated commit failure");
            committed = true;
            events.add("commit");
        }
        @Override public void abandon() { abandoned = true; events.add("abandon"); }
        int index(String event) { return events.indexOf(event); }
    }

    private static byte[] pattern(int size) {
        byte[] data = new byte[size];
        for (int i = 0; i < size; i++) data[i] = (byte) ((i * 31 + i / 251) & 0xff);
        return data;
    }

    public static void main(String[] args) throws Exception {
        byte[] apk = pattern(200123);

        // Successful path: multiple writes, complete bytes, all streams closed first.
        FakeSession ok = new FakeSession();
        TrackingInput okInput = new TrackingInput(apk, ok.events);
        byte[] observedBeforeCommit;
        PackageInstallFlow.writeAndCommit(okInput, ok, "base.apk", apk.length);
        observedBeforeCommit = ok.output.data();
        check(Arrays.equals(observedBeforeCommit, apk), "copied every byte across buffer boundaries");
        check(ok.committed && !ok.abandoned, "successful write seals once without abandoning");
        check(ok.output.closed && okInput.closed, "session output and APK input are both closed");
        check(ok.index("flush") >= 0 && ok.index("fsync") > ok.index("flush"), "flush and fsync happen before closing");
        check(ok.index("fsync") < ok.index("output-close"), "fsync precedes output close");
        check(ok.index("output-close") < ok.index("commit-attempt"), "output closes before commit begins");
        check(ok.index("input-close") < ok.index("commit-attempt"), "input closes before commit begins");
        check(ok.events.equals(Arrays.asList("open", "flush", "fsync", "output-close", "input-close", "commit-attempt", "commit")), "successful lifecycle order");

        // Native rejection path: if commit rejects, the caller must abandon, never report success.
        FakeSession commitFail = new FakeSession();
        commitFail.failCommit = true;
        boolean threw = false;
        try { PackageInstallFlow.writeAndCommit(new ByteArrayInputStream(apk), commitFail, "base.apk", apk.length); }
        catch (IOException expected) { threw = expected.getMessage().contains("commit failure"); }
        check(threw, "failed commit propagates");
        check(!commitFail.committed && commitFail.abandoned, "failed commit abandons session");
        check(commitFail.index("output-close") < commitFail.index("commit-attempt"), "failed commit still receives closed streams");
        check(!commitFail.events.contains("commit"), "failure cannot be recorded as a successful commit");

        // A failed open must abandon and close the already-opened input stream.
        FakeSession openFail = new FakeSession();
        openFail.failOpen = true;
        TrackingInput openFailInput = new TrackingInput(apk, new ArrayList<>());
        threw = false;
        try { PackageInstallFlow.writeAndCommit(openFailInput, openFail, "base.apk", apk.length); }
        catch (IOException expected) { threw = expected.getMessage().contains("open failure"); }
        check(threw && openFail.abandoned && !openFail.committed, "open failure abandons without committing");
        check(openFailInput.closed, "input closes when opening the session stream fails");
        check(!openFail.events.contains("commit-attempt"), "open failure never tries commit");

        // A failed fsync after writing must not seal a possibly incomplete package.
        FakeSession fsyncFail = new FakeSession();
        fsyncFail.failFsync = true;
        threw = false;
        try { PackageInstallFlow.writeAndCommit(new ByteArrayInputStream(apk), fsyncFail, "base.apk", apk.length); }
        catch (IOException expected) { threw = expected.getMessage().contains("fsync failure"); }
        check(threw && fsyncFail.abandoned && !fsyncFail.committed, "fsync failure abandons without committing");
        check(fsyncFail.output.closed, "output still closes after fsync failure");
        check(!fsyncFail.events.contains("commit-attempt"), "fsync failure never tries commit");

        System.out.println("ALL PACKAGE INSTALL FLOW TESTS PASSED (" + checks + " checks)");
    }
}
