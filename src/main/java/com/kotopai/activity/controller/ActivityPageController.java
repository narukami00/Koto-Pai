package com.kotopai.activity.controller;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.kotopai.activity.domain.ActivityType;
import com.kotopai.activity.service.ActivityItem;
import com.kotopai.activity.service.ActivityService;
import com.kotopai.common.web.PersonNames;
import com.kotopai.friend.service.FriendService;
import com.kotopai.outing.port.CurrentUserProvider;

@Controller
public class ActivityPageController {

	private static final Pattern USER_REF = Pattern.compile("\\b[Uu]ser #(\\d+)\\b");

	private final ActivityService activities;
	private final FriendService friendService;
	private final PersonNames people;
	private final CurrentUserProvider currentUser;

	public ActivityPageController(
			ActivityService activities,
			FriendService friendService,
			PersonNames people,
			CurrentUserProvider currentUser) {
		this.activities = activities;
		this.friendService = friendService;
		this.people = people;
		this.currentUser = currentUser;
	}

	@GetMapping("/activity")
	public String activity(
			@RequestParam(required = false) Long friendId,
			@RequestParam(required = false) ActivityType type,
			Model model) {
		long actorId = currentUser.currentUserId();
		List<ActivityItem> items = activities.timeline(actorId, friendId, type).stream()
				.map(item -> new ActivityItem(
						item.id(), item.actorId(), item.subjectUserId(), item.relatedUserId(),
						item.type(), item.outingId(), item.debtId(), item.delegationId(),
						item.amount(), resolveUserNames(item.description()), item.createdAt()))
				.toList();
		model.addAttribute("activities", items);
		model.addAttribute("friends", friendService.friendsOf(actorId));
		model.addAttribute("types", ActivityType.values());
		model.addAttribute("selectedFriendId", friendId);
		model.addAttribute("selectedType", type);
		return "activity/index";
	}

	private String resolveUserNames(String text) {
		if (text == null || text.isBlank()) {
			return text;
		}
		Matcher m = USER_REF.matcher(text);
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			long id = Long.parseLong(m.group(1));
			m.appendReplacement(sb, Matcher.quoteReplacement(people.nameOf(id)));
		}
		m.appendTail(sb);
		return sb.toString();
	}
}
