import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.Restriction;
import org.apache.maven.artifact.versioning.VersionRange;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Answers Forge's dependency question exactly as FML 47 asks it: {@code VersionRange.createFromVersionSpec(range)} (through
 * forgespi's {@code MavenVersionAdapter}) and {@code containsVersion(new DefaultArtifactVersion(version))} (ModSorter, ModInfo),
 * using whichever maven-artifact jar is on the class path. tools/dependency_contract.py runs it with the jar the target loader
 * resolves (pinned with its hash in tools/compat-fixtures.json) as a single-file program:
 *
 * <pre>java -cp maven-artifact-3.8.5.jar tools/contract/MavenRangeOracle.java &lt; queries</pre>
 *
 * Input, one query per line: {@code IN<TAB>range<TAB>version} (membership) or {@code BOUNDS<TAB>range} (the parsed restrictions).
 * Output, one line per query: {@code IN}, {@code OUT}, {@code BOUNDS<TAB>lower<TAB>[|(<TAB>upper<TAB>]|)...} (an empty bound
 * means unbounded; a soft requirement such as {@code 1.0} is reported as {@code SOFT<TAB>1.0}), or {@code INVALID<TAB>message}.
 * The first line identifies the implementation: {@code IMPL<TAB>version<TAB>location}. Never part of the shipped mod.
 */
public final class MavenRangeOracle {
    public static void main(String[] args) throws Exception {
        Package pkg = VersionRange.class.getPackage();
        String impl = pkg == null || pkg.getImplementationVersion() == null ? "unknown" : pkg.getImplementationVersion();
        System.out.println("IMPL\t" + impl + "\t" + VersionRange.class.getProtectionDomain().getCodeSource().getLocation());
        try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isEmpty()) continue;
                String[] q = line.split("\t", -1);
                try {
                    if (q.length == 3 && q[0].equals("IN")) {
                        VersionRange range = VersionRange.createFromVersionSpec(q[1]);
                        System.out.println(range.containsVersion(new DefaultArtifactVersion(q[2])) ? "IN" : "OUT");
                    } else if (q.length == 2 && q[0].equals("BOUNDS")) {
                        VersionRange range = VersionRange.createFromVersionSpec(q[1]);
                        if (range.getRecommendedVersion() != null) {
                            System.out.println("SOFT\t" + range.getRecommendedVersion());
                            continue;
                        }
                        StringBuilder out = new StringBuilder("BOUNDS");
                        for (Restriction r : range.getRestrictions()) {
                            out.append('\t').append(r.getLowerBound() == null ? "" : r.getLowerBound().toString())
                                    .append('\t').append(r.isLowerBoundInclusive() ? '[' : '(')
                                    .append('\t').append(r.getUpperBound() == null ? "" : r.getUpperBound().toString())
                                    .append('\t').append(r.isUpperBoundInclusive() ? ']' : ')');
                        }
                        System.out.println(out);
                    } else {
                        System.out.println("INVALID\tmalformed query");
                    }
                } catch (Exception e) {
                    System.out.println("INVALID\t" + e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()).replace('\n', ' ').replace('\t', ' '));
                }
            }
        }
    }
}
