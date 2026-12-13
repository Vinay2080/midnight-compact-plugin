package dev.verloren.midnight.psi;

import com.intellij.lang.ASTNode;
import com.intellij.openapi.util.RecursionGuard;
import com.intellij.openapi.util.RecursionManager;
import com.intellij.openapi.util.TextRange;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.PsiReferenceBase;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.IncorrectOperationException;
import dev.verloren.midnight.lexer.CompactTokenTypes;
import dev.verloren.midnight.parser.CompactElementTypes;
import dev.verloren.midnight.resolve.CompactResolveUtil;
import dev.verloren.midnight.type.CompactLedgerAdtRegistry;
import dev.verloren.midnight.type.CompactPrimitiveType;
import dev.verloren.midnight.type.CompactType;
import dev.verloren.midnight.type.CompactTypeInferenceUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * PSI implementation of a call/invocation expression wrapping an AST composite node.
 *
 * <h3>IntelliJ Platform Lifecycle &amp; Subsystem Role</h3>
 * <p>Instantiated by {@link CompactElementFactory#createElement(ASTNode)} when parsing
 * {@link CompactElementTypes#CALL_EXPR}. Covers two syntactic shapes produced by the parser:
 * <ul>
 *   <li><b>Plain Calls:</b> {@code transfer(to, amount)} or {@code genericCirc<T>(arg)}.</li>
 *   <li><b>Dot-Method Calls:</b> {@code _map.member(k)}, chained {@code _map.lookup(k).member(a)},
 *       {@code kernel.caller()}, or cross-contract calls {@code token.transfer(to, amt)}.</li>
 * </ul>
 * </p>
 *
 * <h3>Call Typing &amp; Callee Resolution Pipeline</h3>
 * <ol>
 *   <li><b>Plain Calls:</b> Resolves the callee reference via {@link #getCalleeReference()}, evaluates the
 *       target circuit/witness/type return type, and substitutes explicit {@code GENERIC_ARGUMENT_LIST} arguments.</li>
 *   <li><b>Dot-Method Calls ({@link #isDotCall()}):</b> Evaluates {@link #getReceiverExpression()} rather than
 *       confusing the receiver variable with the callee method. External contract receivers dispatch to the
 *       matching {@link CompactExternalCircuit}; Ledger ADT and {@code Kernel} receivers dispatch through
 *       {@link CompactLedgerAdtRegistry#resolveReturnType(CompactType, String)}.</li>
 * </ol>
 *
 * <h3>Threading Contract</h3>
 * <ul>
 *   <li><b>Read Action:</b> Calling {@link #getType()}, {@link #getCalleeReference()}, {@link #resolveCallee()},
 *       and reference helpers requires an active platform Read Action ({@code @RequiresReadLock}).</li>
 *   <li><b>Write Action:</b> Read-only expression; modifications occur via editor commands.</li>
 * </ul>
 *
 * @see CompactExpression
 * @see CompactReferenceExprImpl
 * @see CompactLedgerAdtRegistry
 * @see CompactTypeInferenceUtil
 */
public class CompactCallExprImpl extends CompactPsiElement implements CompactExpression {
  /**
   * Guards against cyclic call type resolution (e.g., self-referencing incomplete local bindings).
   */
  private static final RecursionGuard<PsiElement> CALL_TYPE_GUARD =
      RecursionManager.createGuard("CompactCallExprType");

  /**
   * Constructs a call expression PSI node wrapping the AST composite node.
   *
   * @param node the AST node representing the call expression
   */
  public CompactCallExprImpl(@NotNull ASTNode node) {
    super(node);
  }

  /**
   * Returns {@code true} if this invocation is a member/method dot-call ({@code receiver.method(args)}).
   *
   * @return {@code true} when a {@link CompactTokenTypes#DOT} child token is present
   */
  public boolean isDotCall() {
    return getNode().findChildByType(CompactTokenTypes.DOT) != null;
  }

  /**
   * Extracts the left-hand receiver expression when {@link #isDotCall()} is {@code true}.
   *
   * @return the receiver {@link CompactExpression} before {@code '.'}, or {@code null} if not a dot-call
   */
  public @Nullable CompactExpression getReceiverExpression() {
    ASTNode dotNode = getNode().findChildByType(CompactTokenTypes.DOT);
    if (dotNode == null) {
      return null;
    }
    int dotOffset = dotNode.getStartOffset();
    for (PsiElement child : getChildren()) {
      if (child instanceof CompactExpression expr && child.getTextRange().getStartOffset() < dotOffset) {
        return expr;
      }
    }
    return null;
  }

  /**
   * Extracts the method identifier leaf token immediately following {@code '.'} on dot-calls.
   *
   * @return method identifier {@link PsiElement}, or {@code null} for plain calls or incomplete syntax
   */
  public @Nullable PsiElement getMethodIdentifier() {
    ASTNode dotNode = getNode().findChildByType(CompactTokenTypes.DOT);
    if (dotNode == null) {
      return null;
    }
    for (ASTNode child = dotNode.getTreeNext(); child != null; child = child.getTreeNext()) {
      if (child.getElementType() == CompactTokenTypes.IDENTIFIER) {
        return child.getPsi();
      }
      if (child.getElementType() == CompactTokenTypes.LPAREN
          || child.getElementType() == CompactElementTypes.EXPRESSION_SEQUENCE
          || child.getElementType() == CompactElementTypes.GENERIC_ARGUMENT_LIST) {
        break;
      }
    }
    return null;
  }

  /**
   * Resolves the static return {@link CompactType} produced by invoking this call expression.
   *
   * @return the resolved or specialized {@link CompactType}, or {@link CompactPrimitiveType#UNKNOWN}
   */
  @Override
  public @NotNull CompactType getType() {
    CompactType computed = CALL_TYPE_GUARD.doPreventingRecursion(this, false,
        () -> isDotCall() ? resolveDotCallType() : resolvePlainCallType());
    return computed != null ? computed : CompactPrimitiveType.UNKNOWN;
  }

  private @NotNull CompactType resolveDotCallType() {
    CompactExpression receiver = getReceiverExpression();
    PsiElement methodId = getMethodIdentifier();
    if (receiver == null || methodId == null) {
      return CompactPrimitiveType.UNKNOWN;
    }
    CompactType receiverType = receiver.getType();
    if (CompactPrimitiveType.UNKNOWN.equals(receiverType)) {
      return CompactPrimitiveType.UNKNOWN;
    }
    CompactExternalCircuit externalCircuit = resolveDotExternalCircuit(receiver, receiverType, methodId.getText());
    if (externalCircuit != null) {
      return externalCircuit.getType();
    }
    return CompactLedgerAdtRegistry.resolveReturnType(receiverType, methodId.getText());
  }

  private @NotNull CompactType resolvePlainCallType() {
    PsiReference ref = getCalleeReference();
    if (ref == null) {
      return CompactPrimitiveType.UNKNOWN;
    }
    PsiElement resolved = ref.resolve();
    if (!(resolved instanceof CompactTypeElement typeElement)) {
      return CompactPrimitiveType.UNKNOWN;
    }
    CompactType returnType = typeElement.getType();
    ASTNode genArgsNode = getNode().findChildByType(CompactElementTypes.GENERIC_ARGUMENT_LIST);
    if (genArgsNode != null) {
      List<String> genericArgs = CompactTypeInferenceUtil.parseGenericArgs(genArgsNode.getText());
      Map<String, String> substitution = CompactTypeInferenceUtil.buildGenericSubstitution(resolved, genericArgs);
      String substitutedName = CompactTypeInferenceUtil.substituteGenerics(returnType.name(), substitution);
      return CompactTypeInferenceUtil.parseType(substitutedName);
    }
    return returnType;
  }

  private @Nullable CompactExternalCircuit resolveDotExternalCircuit(
      @NotNull CompactExpression receiver,
      @NotNull CompactType receiverType,
      @NotNull String methodName
  ) {
    CompactExternalContractDeclaration contract = resolveReceiverContractFromDecl(receiver);
    if (contract != null) {
      return findCircuitInContract(contract, methodName);
    }
    String rawTypeName = CompactTypeInferenceUtil.getRawTypeName(receiverType.name());
    if (rawTypeName.isEmpty() || "Unknown".equalsIgnoreCase(rawTypeName)) {
      return null;
    }
    for (CompactNamedElement target : CompactResolveUtil.resolveType(rawTypeName, this)) {
      CompactNamedElement unwrapped = target instanceof CompactImportElementImpl importElement
          ? CompactResolveUtil.resolveImportElementSource(importElement)
          : target;
      if (unwrapped instanceof CompactExternalContractDeclaration resolvedContract) {
        CompactExternalCircuit match = findCircuitInContract(resolvedContract, methodName);
        if (match != null) {
          return match;
        }
      }
    }
    return null;
  }

  private @Nullable CompactExternalContractDeclaration resolveReceiverContractFromDecl(@NotNull CompactExpression receiver) {
    if (!(receiver instanceof CompactReferenceExprImpl refExpr)) {
      return null;
    }
    PsiElement decl = refExpr.resolve();
    if (decl == null) {
      return null;
    }
    CompactTypeReferenceImpl typeRef = PsiTreeUtil.findChildOfType(decl, CompactTypeReferenceImpl.class);
    return unwrapContractTypeRef(typeRef, 0);
  }

  private static @Nullable CompactExternalContractDeclaration unwrapContractTypeRef(
      @Nullable CompactTypeReferenceImpl typeRef,
      int depth
  ) {
    if (typeRef == null || depth > 5) {
      return null;
    }
    PsiElement target = typeRef.resolveTargetDeclaration();
    if (target instanceof CompactExternalContractDeclaration contract) {
      return contract;
    }
    if (target instanceof CompactTypeDefinitionImpl typeDef) {
      return unwrapContractTypeRef(PsiTreeUtil.findChildOfType(typeDef, CompactTypeReferenceImpl.class), depth + 1);
    }
    return null;
  }

  private static @Nullable CompactExternalCircuit findCircuitInContract(
      @NotNull CompactExternalContractDeclaration contract,
      @NotNull String methodName
  ) {
    for (CompactExternalCircuit circuit : contract.getCircuits()) {
      if (methodName.equals(circuit.getName())) {
        return circuit;
      }
    }
    return null;
  }

  /**
   * Returns the PSI reference pointing to the called target element.
   *
   * <p>For plain calls, delegates to the child {@link CompactReferenceExprImpl} (or this node's value reference).
   * For dot-calls, only returns a reference when the target resolves to a {@link CompactExternalCircuit} on an
   * external contract declaration, preventing Ledger ADT or {@code Kernel} calls from falsely resolving to
   * their receiver declaration.</p>
   *
   * @return the callee {@link PsiReference}, or {@code null} if unresolvable or built-in ADT method
   */
  public @Nullable PsiReference getCalleeReference() {
    if (isDotCall()) {
      return createExternalCircuitReference();
    }
    CompactReferenceExprImpl refExpr = PsiTreeUtil.getChildOfType(this, CompactReferenceExprImpl.class);
    if (refExpr != null) {
      return refExpr.getReference();
    }
    return getReference();
  }

  /**
   * Resolves the target callee declaration directly.
   *
   * @return the resolved {@link PsiElement} declaration, or {@code null} if unresolved or built-in ADT method
   */
  public @Nullable PsiElement resolveCallee() {
    PsiReference ref = getCalleeReference();
    return ref != null ? ref.resolve() : null;
  }

  /**
   * Returns the PSI reference attached to this call expression.
   *
   * @return a {@link PsiReference} pointing to the callee, or {@code null} for Ledger ADT / unresolved dot-calls
   */
  @Override
  public @Nullable PsiReference getReference() {
    if (isDotCall()) {
      return createExternalCircuitReference();
    }
    return CompactPsiUtil.createIdentifierValueReference(this);
  }

  private @Nullable PsiReference createExternalCircuitReference() {
    CompactExpression receiver = getReceiverExpression();
    PsiElement methodId = getMethodIdentifier();
    if (receiver == null || methodId == null) {
      return null;
    }
    if (resolveDotExternalCircuit(receiver, receiver.getType(), methodId.getText()) == null) {
      return null;
    }
    int relStart = methodId.getTextRange().getStartOffset() - getTextRange().getStartOffset();
    if (relStart < 0) {
      return null;
    }
    return new PsiReferenceBase<>(this, TextRange.from(relStart, methodId.getTextLength()), false) {
      @Override
      public @Nullable PsiElement resolve() {
        CompactExpression recv = getReceiverExpression();
        PsiElement id = getMethodIdentifier();
        if (recv == null || id == null) {
          return null;
        }
        return resolveDotExternalCircuit(recv, recv.getType(), id.getText());
      }

      @Override
      public PsiElement handleElementRename(@NotNull String newElementName) throws IncorrectOperationException {
        PsiElement id = getMethodIdentifier();
        if (id == null) {
          throw new IncorrectOperationException("Missing method identifier for dot-call rename");
        }
        id.replace(CompactElementFactory.createIdentifierLeaf(getProject(), newElementName));
        return CompactCallExprImpl.this;
      }
    };
  }

  /**
   * Returns all PSI references attached to this call expression.
   *
   * @return an array containing the primary reference, or {@link PsiReference#EMPTY_ARRAY}
   */
  @Override
  public PsiReference @NotNull [] getReferences() {
    PsiReference ref = getReference();
    return ref != null ? new PsiReference[]{ref} : PsiReference.EMPTY_ARRAY;
  }
}
