package com.kotopai.ledger.controller;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.kotopai.ledger.domain.Debt;
import com.kotopai.ledger.domain.DebtStatus;
import com.kotopai.ledger.domain.Payment;
import com.kotopai.ledger.domain.PaymentStatus;
import com.kotopai.ledger.repository.DebtRepository;
import com.kotopai.ledger.repository.PaymentRepository;
import com.kotopai.ledger.service.DebtHistoryItem;
import com.kotopai.ledger.service.DisputeService;
import com.kotopai.ledger.service.LedgerOperationException;
import com.kotopai.ledger.service.LedgerOperationException.Reason;
import com.kotopai.ledger.service.LedgerService;
import com.kotopai.ledger.service.PaymentService;
import com.kotopai.ledger.service.SettlementFacade;
import com.kotopai.outing.port.CurrentUserProvider;
import org.springframework.transaction.annotation.Transactional;

@Controller
public class SettlePageController {

	private final SettlementFacade settlement;
	private final LedgerService ledger;
	private final PaymentService payments;
	private final DisputeService disputes;
	private final DebtRepository debtRepository;
	private final PaymentRepository paymentRepository;
	private final CurrentUserProvider currentUser;

	public SettlePageController(
			SettlementFacade settlement,
			LedgerService ledger,
			PaymentService payments,
			DisputeService disputes,
			DebtRepository debtRepository,
			PaymentRepository paymentRepository,
			CurrentUserProvider currentUser) {
		this.settlement = settlement;
		this.ledger = ledger;
		this.payments = payments;
		this.disputes = disputes;
		this.debtRepository = debtRepository;
		this.paymentRepository = paymentRepository;
		this.currentUser = currentUser;
	}

	@GetMapping("/settle")
	public String settle(Model model) {
		long actorId = currentUser.currentUserId();
		List<DebtHistoryItem> allDebts = ledger.debtsFor(actorId);
		List<DebtHistoryItem> openDebts = allDebts.stream()
				.filter(debt -> debt.status().contributesToBalance()).toList();
		List<DebtHistoryItem> disputedDebts = allDebts.stream()
				.filter(debt -> debt.status() == DebtStatus.DISPUTED).toList();
		Map<Long, List<Payment>> pendingPayments = new LinkedHashMap<>();
		for (DebtHistoryItem debt : openDebts) {
			List<Payment> pending = paymentRepository.findAllByDebtIdOrderByCreatedAtDesc(debt.debtId()).stream()
					.filter(p -> p.getStatus() == PaymentStatus.PENDING_CONFIRMATION)
					.toList();
			if (!pending.isEmpty()) {
				pendingPayments.put(debt.debtId(), pending);
			}
		}
		model.addAttribute("userId", actorId);
		model.addAttribute("debts", openDebts);
		model.addAttribute("disputedDebts", disputedDebts);
		model.addAttribute("pendingPayments", pendingPayments);
		model.addAttribute("suggestions", settlement.delegationSuggestions(actorId));
		return "ledger/settle";
	}

	@PostMapping("/settle/debts/{debtId}/pay")
	public String recordPayment(
			@PathVariable long debtId,
			@RequestParam BigDecimal amount) {
		payments.record(debtId, currentUser.currentUserId(), amount);
		return "redirect:/settle?paid";
	}

	@PostMapping("/settle/payments/{paymentId}/confirm")
	public String confirmPayment(@PathVariable long paymentId) {
		payments.confirm(paymentId, currentUser.currentUserId());
		return "redirect:/settle?confirmed";
	}

	@PostMapping("/settle/debts/{debtId}/dispute")
	public String disputeDebt(
			@PathVariable long debtId,
			@RequestParam(defaultValue = "Disputed from Settle up") String reason) {
		disputes.dispute(debtId, currentUser.currentUserId(), reason);
		return "redirect:/settle?disputed";
	}

	@PostMapping("/settle/debts/{debtId}/reopen")
	@Transactional
	public String reopenDebt(@PathVariable long debtId) {
		long actorId = currentUser.currentUserId();
		Debt debt = debtRepository.findById(debtId)
				.orElseThrow(() -> new LedgerOperationException(Reason.NOT_FOUND, "Debt not found"));
		if (!debt.getDebtorId().equals(actorId) && !debt.getCreditorId().equals(actorId)) {
			throw new LedgerOperationException(Reason.FORBIDDEN, "Only the debtor or creditor can reopen this debt");
		}
		debt.reopen();
		return "redirect:/settle?reopened";
	}

	@PostMapping("/settle/delegations")
	public String delegate(
			@RequestParam long incomingDebtId,
			@RequestParam long outgoingDebtId,
			@RequestParam BigDecimal amount) {
		settlement.delegate(currentUser.currentUserId(), incomingDebtId, outgoingDebtId, amount);
		return "redirect:/settle?delegated";
	}
}
