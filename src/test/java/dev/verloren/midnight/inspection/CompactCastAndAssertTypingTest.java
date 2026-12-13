package dev.verloren.midnight.inspection;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import dev.verloren.midnight.CompactFileType;

import java.util.List;

public class CompactCastAndAssertTypingTest extends CompactInspectionTestBase {

  public void testAssertExpressionEvaluatesToVoid() {
    String code = """
            circuit check(flag: Boolean): [] {
              return assert(flag, "must be true");
            }
            circuit badAssert(flag: Boolean): Field {
              return assert(flag, "must be true");
            }
            """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> typeErrors = myFixture.doHighlighting().stream()
        .filter(h -> h.getDescription() != null && h.getDescription().contains("Type mismatch"))
        .toList();
    assertEquals("Only badAssert returning Void in Field circuit should report type mismatch", 1, typeErrors.size());
  }

  public void testInvalidForeignFieldAndNonFieldCastsFlagged() {
    String code = """
            enum Choice { A, B }
            circuit badCasts(s: Secp256r1Scalar, j: JubjubScalar): [] {
              const u = s as Uint<64>;
              const b = j as Boolean;
              const e = j as Choice;
            }
            """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> castErrors = myFixture.doHighlighting().stream()
        .filter(h -> h.getDescription() != null && h.getDescription().contains("Cannot cast"))
        .toList();
    assertEquals("Should flag 3 forbidden casts (to Uint, Boolean, Enum)", 3, castErrors.size());
  }

  public void testJubjubScalarBytes32BidirectionalCastAllowed() {
    String code = """
            circuit convert(j: JubjubScalar, b: Bytes<32>): [] {
              const b2 = j as Bytes<32>;
              const j2 = b as JubjubScalar;
            }
            """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> problems = myFixture.doHighlighting().stream()
        .filter(h -> h.getSeverity().myVal >= com.intellij.lang.annotation.HighlightSeverity.WARNING.myVal
            && h.getDescription() != null)
        .toList();
    assertTrue("JubjubScalar <-> Bytes<32> casts should be allowed: " + problems, problems.isEmpty());
  }

  public void testSha512RejectsOpaqueInputs() {
    String code = """
            import CompactStandardLibrary;
            circuit hashOpaque(msg: Opaque<"string">): Bytes<64> {
              return sha512(msg);
            }
            """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> problems = myFixture.doHighlighting();
    boolean flagged = problems.stream()
        .anyMatch(h -> h.getDescription() != null && h.getDescription().contains("Opaque"));
    assertTrue("sha512(Opaque) should be flagged: " + problems, flagged);
  }
}
