package dev.verloren.midnight.inspection;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import dev.verloren.midnight.CompactFileType;

import java.util.List;

/**
 * Focused regression tests for dot-call type inference, aliased generics,
 * void return statements, and recursion fallback guards.
 */
public class CompactDotCallMismatchInspectionTest extends CompactInspectionTestBase {

  public void testLedgerMapCallsNoFalsePositives() {
    String code = """
        type Identifier = Either<Bytes<32>, ContractAddress>;
        ledger _operatorRoles: Map<Bytes<32>,
                                   Map<Identifier, Boolean>>;
        ledger _adminRoles: Map<Bytes<32>, Bytes<32>>;

        circuit hasRole(roleId: Bytes<32>, account: Identifier): Boolean {
          if (_operatorRoles.member(disclose(roleId)) &&
              _operatorRoles.lookup(roleId).member(disclose(account))) {
            return _operatorRoles.lookup(roleId).lookup(disclose(account));
          } else {
            return false;
          }
        }

        circuit getRoleAdmin(roleId: Bytes<32>): Bytes<32> {
          if (_adminRoles.member(disclose(roleId))) {
            return _adminRoles.lookup(disclose(roleId));
          }
          return default<Bytes<32>>;
        }

        circuit grantRole(roleId: Bytes<32>, account: Identifier): Boolean {
          if (!_operatorRoles.member(disclose(roleId))) {
            _operatorRoles.insert(disclose(roleId), default<Map<Identifier, Boolean>>);
          }
          _operatorRoles.lookup(roleId).insert(disclose(account), true);
          return true;
        }
        """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> problems = filterErrorsAndWarnings(myFixture.doHighlighting());
    assertTrue("Valid Ledger Map dot-calls should produce zero problems, found: " + problems, problems.isEmpty());
  }

  public void testLedgerMapLookupActualTypeMismatchStillFlagged() {
    String code = """
        ledger _adminRoles: Map<Bytes<32>, Bytes<32>>;
        circuit badCondition(id: Bytes<32>): Boolean {
          if (_adminRoles.lookup(id)) {
            return true;
          }
          return _adminRoles.lookup(id);
        }
        """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> mismatches = filterErrorsAndWarnings(myFixture.doHighlighting());
    assertTrue("Should flag Bytes<32> in if condition",
        mismatches.stream().anyMatch(h -> h.getDescription().contains("Boolean expected in 'if' condition, got 'Bytes<32>'")));
    assertTrue("Should flag Bytes<32> returned from Boolean circuit",
        mismatches.stream().anyMatch(h -> h.getDescription().contains("Type mismatch: expected 'Boolean', got 'Bytes<32>'")));
  }

  public void testIncompleteAndUnknownDotCallNoErrorsOrCrash() {
    String code = """
        ledger _adminRoles: Map<Bytes<32>, Bytes<32>>;
        circuit test(id: Bytes<32>): [] {
          if (_adminRoles.unknownMethod(id)) {
            const x = _adminRoles.member(;
          }
        }
        """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> problems = myFixture.doHighlighting().stream()
        .filter(h -> h.getDescription() != null
            && (h.getDescription().contains("Type mismatch")
                || h.getDescription().contains("Boolean expected")
                || h.getDescription().contains("Cannot compare")))
        .toList();
    assertTrue("Unknown methods and incomplete dot-calls should produce zero false positives, found: " + problems,
        problems.isEmpty());
  }

  public void testImportedTypeAliasAndPrefixedImportInMapNoFalsePositives() {
    myFixture.addFileToProject("Identifier.compact", """
        module Identifier {
          export type Identifier = Either<Bytes<32>, ContractAddress>;
        }
        """);
    myFixture.addFileToProject("ElGamal.compact", """
        module ElGamal {
          export struct Ciphertext { c1: Bytes<32>, c2: Bytes<32> }
        }
        """);
    myFixture.configureByText("Token.compact", """
        import { Identifier } from "./Identifier";
        import "./ElGamal" prefix ElGamal_;

        type RoleMap = Map<Bytes<32>, Boolean>;
        type MyMap<Key, Val> = Map<Key, Val>;
        export new type RoleId = Bytes<32>;

        ledger _owners: Map<Uint<128>, Identifier>;
        ledger _balances: Map<Bytes<32>, ElGamal_Ciphertext>;
        ledger _nested: Map<RoleId, RoleMap>;
        ledger _generic: MyMap<Bytes<32>, Boolean>;

        export circuit ownerOf(id: Uint<128>): Identifier {
          return _owners.lookup(disclose(id));
        }

        export circuit balanceOf(k: Bytes<32>): ElGamal_Ciphertext {
          return _balances.lookup(disclose(k));
        }

        export circuit hasNested(r: RoleId, k: Bytes<32>): Boolean {
          return _nested.lookup(r).member(k) && _generic.lookup(k);
        }
        """);
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    List<HighlightInfo> problems = filterErrorsAndWarnings(myFixture.doHighlighting());
    assertTrue("Imported aliases, prefixed types, and non-T generic params must produce zero mismatches, found: " + problems,
        problems.isEmpty());
  }

  public void testVoidMutationReturnedInEmptyTupleCircuitNoFalsePositive() {
    String code = """
        ledger _tokenURIs: Map<Uint<128>, Opaque<"string">>;
        export circuit setTokenURI(id: Uint<128>, uri: Opaque<"string">): [] {
          return _tokenURIs.insert(disclose(id), disclose(uri));
        }
        """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> problems = filterErrorsAndWarnings(myFixture.doHighlighting());
    assertTrue("Returning Void expression from [] circuit should not trigger type mismatch, found: " + problems,
        problems.isEmpty());
  }

  public void testGenericStructFieldAndVectorElementMapCalls() {
    String code = """
        struct Result<TVal, TErr> {
          m: Map<Bytes<32>, TVal>,
          err: TErr
        }
        ledger _maps: Vector<2, Map<Bytes<32>, Boolean>>;

        circuit check(r: Result<Boolean, Field>, k: Bytes<32>): Boolean {
          return r.m.lookup(k) && _maps[0].member(k);
        }
        """;
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> problems = filterErrorsAndWarnings(myFixture.doHighlighting());
    assertTrue("Generic struct field & Vector element Map calls should produce zero false positives, found: " + problems,
        problems.isEmpty());
  }

  public void testDotCallSameNameAsCircuitNoFalseRecursion() {
    String code = """
        ledger _maps: Map<Bytes<32>, Map<Bytes<32>, Boolean>>;
        circuit getMap(k: Bytes<32>): Map<Bytes<32>, Boolean> {
          return _maps.lookup(k);
        }
        circuit acc(acc: Counter): Uint<64> {
          return acc.read();
        }
        circuit x(k: Bytes<32>): Boolean {
          return getMap(k).member(x);
        }
        """;
    myFixture.enableInspections(CompactRecursiveCircuitInspection.class);
    myFixture.configureByText(CompactFileType.INSTANCE, code);
    List<HighlightInfo> problems = filterErrorsAndWarnings(myFixture.doHighlighting());
    assertTrue("Dot-calls sharing names with enclosing circuits must not trigger false recursion, found: " + problems,
        problems.isEmpty());
  }

  public void testAccessControlContractPatternsNoTypeMismatchFalsePositives() {
    myFixture.addFileToProject("identifier/Identifier.compact", IDENTIFIER_FIXTURE);
    myFixture.addFileToProject("utils/Utils.compact", UTILS_FIXTURE);
    var accessFile = myFixture.addFileToProject("access/AccessControl.compact", ACCESS_CONTROL_FIXTURE);
    myFixture.openFileInEditor(accessFile.getVirtualFile());
    myFixture.enableInspections(CompactTypeMismatchInspection.class);
    List<HighlightInfo> problems = filterErrorsAndWarnings(myFixture.doHighlighting());
    assertTrue("AccessControl contract patterns should produce zero CompactTypeMismatch problems, found: " + problems,
        problems.isEmpty());
  }

  private static final String IDENTIFIER_FIXTURE = """
      module Identifier {
        export type Identifier = Either<Bytes<32>, ContractAddress>;
        export struct Caller {
          identifier: Identifier;
        }
      }
      """;

  private static final String UTILS_FIXTURE = """
      module Utils {
        export pure circuit canonicalize<T1, T2>(value: Either<T1, T2>): Either<T1, T2> {
          return value.is_left
            ? Either<T1, T2>{ is_left: true, left: value.left, right: default<T2> }
            : Either<T1, T2>{ is_left: false, left: default<T1>, right: value.right };
        }
        export pure circuit isTargetZero(target: Either<Bytes<32>, ContractAddress>): Boolean {
          return target.is_left ? target.left == default<Bytes<32>> : target.right == default<ContractAddress>;
        }
        export circuit selfAddress(): ContractAddress {
          return kernel.self();
        }
      }
      """;

  private static final String ACCESS_CONTROL_FIXTURE = """
      module AccessControl {
        import { Caller, Identifier } from "../identifier/Identifier";
        import "../utils/Utils" prefix Utils_;

        export ledger _operatorRoles: Map<Bytes<32>, Map<Identifier, Boolean>>;
        export ledger _adminRoles: Map<Bytes<32>, Bytes<32>>;

        export pure circuit DEFAULT_ADMIN_ROLE(): Bytes<32> {
          return default<Bytes<32>>;
        }

        export circuit hasRole(roleId: Bytes<32>, account: Identifier): Boolean {
          const canonAcct = Utils_canonicalize<Bytes<32>, ContractAddress>(account);
          return _hasRole(roleId, canonAcct);
        }

        circuit _hasRole(roleId: Bytes<32>, account: Identifier): Boolean {
          if (_operatorRoles.member(disclose(roleId)) &&
              _operatorRoles.lookup(roleId).member(disclose(account))) {
            return _operatorRoles.lookup(roleId).lookup(disclose(account));
          } else {
            return false;
          }
        }

        export circuit getRoleAdmin(roleId: Bytes<32>): Bytes<32> {
          if (_adminRoles.member(disclose(roleId))) {
            return _adminRoles.lookup(disclose(roleId));
          }
          return DEFAULT_ADMIN_ROLE();
        }

        export circuit _unsafeGrantRole(roleId: Bytes<32>, account: Identifier): Boolean {
          const canonAcct = Utils_canonicalize<Bytes<32>, ContractAddress>(account);
          assert(!Utils_isTargetZero(canonAcct), "AccessControl: invalid account");
          if (_hasRole(roleId, canonAcct)) {
            return false;
          }
          if (!_operatorRoles.member(disclose(roleId))) {
            _operatorRoles.insert(disclose(roleId), default<Map<Identifier, Boolean>>);
          }
          _operatorRoles.lookup(roleId).insert(disclose(canonAcct), true);
          return true;
        }
      }
      """;

  private static List<HighlightInfo> filterErrorsAndWarnings(List<HighlightInfo> highlights) {
    return highlights.stream()
        .filter(h -> h.getSeverity() == HighlightSeverity.ERROR
            || h.getSeverity() == HighlightSeverity.WARNING
            || h.getSeverity() == HighlightSeverity.WEAK_WARNING)
        .toList();
  }
}
