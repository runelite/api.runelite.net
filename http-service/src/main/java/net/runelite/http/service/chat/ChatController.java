/*
 * Copyright (c) 2018, Adam <Adam@sigterm.info>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.http.service.chat;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.collect.ImmutableMap;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.http.api.RuneLiteAPI;
import net.runelite.http.service.util.exception.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/chat")
public class ChatController
{
	private static final Pattern STRING_VALIDATION = Pattern.compile("[^a-zA-Z0-9' -]");
	private static final int STRING_MAX_LENGTH = 50;
	private static final int MAX_LAYOUT_ROOMS = 16;
	private static final int MAX_PETS = 256;

	@lombok.Value
	private static class CacheKey
	{
		String player;
		String key;
	}

	private final ChatService chatService;
	private final int cacheTtl;
	private final Cache<CacheKey, Map<String, Object>> cache;
	private final Cache<CacheKey, Integer> killCountCache;
	private final int maxValueSize;

	@Autowired
	public ChatController(
		ChatService chatService,
		@Value("${chat.cache.ttl:120}") int cacheTtl,
		@Value("${chat.maxvaluesize:1024}") int maxValueSize
	)
	{
		this.chatService = chatService;
		this.cacheTtl = cacheTtl;
		this.cache = CacheBuilder.newBuilder()
			.expireAfterWrite(cacheTtl, TimeUnit.SECONDS)
			.maximumSize(128L)
			.build();
		this.killCountCache = CacheBuilder.newBuilder()
			.expireAfterWrite(cacheTtl, TimeUnit.SECONDS)
			.maximumSize(128L)
			.build();
		this.maxValueSize = maxValueSize;
	}

	@PostMapping("/kc")
	public void submitKc(@RequestParam String name, @RequestParam String boss, @RequestParam int kc)
	{
		if (kc <= 0)
		{
			return;
		}

		chatService.set(name, "kc." + boss, ImmutableMap.of("kc", kc));
		killCountCache.put(new CacheKey(name, boss), kc);
	}

	@GetMapping("/kc")
	public int getKc(@RequestParam String name, @RequestParam String boss)
	{
		Integer kc = killCountCache.getIfPresent(new CacheKey(name, boss));
		if (kc == null)
		{
			Map<String, Object> value = chatService.get(name, "kc." + boss);
			kc = value == null ? null : ((Number) value.get("kc")).intValue();
			if (kc != null)
			{
				killCountCache.put(new CacheKey(name, boss), kc);
			}
		}

		if (kc == null)
		{
			throw new NotFoundException();
		}
		return kc;
	}

	@PostMapping("/qp")
	public void submitQp(@RequestParam String name, @RequestParam int qp)
	{
		if (qp < 0)
		{
			return;
		}

		chatService.set(name, "qp", ImmutableMap.of("qp", qp));
	}

	@GetMapping("/qp")
	public int getQp(@RequestParam String name)
	{
		Map<String, Object> value = chatService.get(name, "qp");
		Integer kc = value == null ? null : ((Number) value.get("qp")).intValue();
		if (kc == null)
		{
			throw new NotFoundException();
		}
		return kc;
	}

	@PostMapping("/gc")
	public void submitGc(@RequestParam String name, @RequestParam int gc)
	{
		if (gc < 0)
		{
			return;
		}

		chatService.set(name, "gc", ImmutableMap.of("gc", gc));
	}

	@GetMapping("/gc")
	public int getKc(@RequestParam String name)
	{
		Map<String, Object> value = chatService.get(name, "gc");
		Integer gc = value == null ? null : ((Number) value.get("gc")).intValue();
		if (gc == null)
		{
			throw new NotFoundException();
		}
		return gc;
	}

	@PostMapping("/task")
	public void submitTask(@RequestParam String name, @RequestParam("task") String taskName, @RequestParam int amount,
		@RequestParam int initialAmount, @RequestParam String location)
	{
		Matcher mTask = STRING_VALIDATION.matcher(taskName);
		Matcher mLocation = STRING_VALIDATION.matcher(location);
		if (mTask.find() || taskName.length() > STRING_MAX_LENGTH ||
			mLocation.find() || location.length() > STRING_MAX_LENGTH)
		{
			return;
		}

		Task task = new Task();
		task.setTask(taskName);
		task.setAmount(amount);
		task.setInitialAmount(initialAmount);
		task.setLocation(location);

		chatService.set(name, "task", ImmutableMap.of(
			"task", task.getTask(),
			"amount", task.getAmount(),
			"initialAmount", task.getInitialAmount(),
			"location", task.getLocation()));
	}

	@GetMapping("/task")
	public ResponseEntity<Task> getTask(@RequestParam String name)
	{
		Map<String, Object> value = chatService.get(name, "task");
		if (value == null)
		{
			return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.build();
		}

		Task task = new Task();
		task.setTask((String) value.get("task"));
		task.setAmount(((Number) value.get("amount")).intValue());
		task.setInitialAmount(((Number) value.get("initialAmount")).intValue());
		task.setLocation((String) value.get("location"));

		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(2, TimeUnit.MINUTES).cachePublic())
			.body(task);
	}

	@PostMapping("/pb")
	public void submitPb(@RequestParam String name, @RequestParam String boss, @RequestParam double pb)
	{
		if (pb < 0)
		{
			return;
		}

		chatService.set(name, "pb." + boss, ImmutableMap.of("pb", pb));
	}

	@GetMapping("/pb")
	public double getPb(@RequestParam String name, @RequestParam String boss)
	{
		Map<String, Object> value = chatService.get(name, "pb." + boss);
		Double pb = value == null ? null : ((Number) value.get("pb")).doubleValue();
		if (pb == null)
		{
			throw new NotFoundException();
		}
		return pb;
	}

	@PostMapping("/duels")
	public void submitDuels(@RequestParam String name, @RequestParam int wins,
							@RequestParam int losses,
							@RequestParam int winningStreak, @RequestParam int losingStreak)
	{
		if (wins < 0 || losses < 0 || winningStreak < 0 || losingStreak < 0)
		{
			return;
		}

		chatService.set(name, "duels", ImmutableMap.of(
			"wins", wins,
			"losses", losses,
			"winningStreak", winningStreak,
			"losingStreak", losingStreak));
	}

	@GetMapping("/duels")
	public Duels getDuels(@RequestParam String name)
	{
		Map<String, Object> value = chatService.get(name, "duels");
		if (value == null)
		{
			throw new NotFoundException();
		}

		Duels duels = new Duels();
		duels.setWins(((Number) value.get("wins")).intValue());
		duels.setLosses(((Number) value.get("losses")).intValue());
		duels.setWinningStreak(((Number) value.get("winningStreak")).intValue());
		duels.setLosingStreak(((Number) value.get("losingStreak")).intValue());
		return duels;
	}

	@PostMapping("/layout")
	public void submitLayout(@RequestParam String name, @RequestBody LayoutRoom[] rooms)
	{
		if (rooms.length > MAX_LAYOUT_ROOMS)
		{
			return;
		}

		chatService.set(name, "layout", ImmutableMap.of("layout", Arrays.stream(rooms)
			.map(Enum::name)
			.toArray(String[]::new)));
	}

	@GetMapping("/layout")
	public LayoutRoom[] getLayout(@RequestParam String name)
	{
		Map<String, Object> value = chatService.get(name, "layout");

		if (value == null)
		{
			throw new NotFoundException();
		}

		return ((List<?>) value.get("layout")).stream()
			.map(Object::toString)
			.map(LayoutRoom::valueOf)
			.toArray(LayoutRoom[]::new);
	}

	@PostMapping("/pets")
	public void submitPetList(@RequestParam String name, @RequestBody int[] petList)
	{
		if (petList.length == 0 || petList.length > MAX_PETS)
		{
			return;
		}

		chatService.set(name, "pets", ImmutableMap.of("pets", petList));
	}

	@GetMapping("/pets")
	public int[] getPetList(@RequestParam String name)
	{
		Map<String, Object> value = chatService.get(name, "pets");
		if (value == null)
		{
			throw new NotFoundException();
		}

		return ((List<?>) value.get("pets")).stream()
			.mapToInt(item -> ((Number) item).intValue())
			.toArray();
	}

	@PostMapping("/submit")
	public void submit(
		@RequestParam String player,
		@RequestParam String key,
		@RequestBody Map<String, Object> value
	)
	{
		for (Object item : value.values())
		{
			if (!isValidValue(item))
			{
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nested objects are not allowed");
			}
		}

		int size = RuneLiteAPI.GSON.toJson(value).getBytes(StandardCharsets.UTF_8).length;
		if (size > maxValueSize)
		{
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Value exceeds maximum size");
		}

		chatService.set(player, key, value);
	}

	private static boolean isValidValue(Object value)
	{
		if (isScalarValue(value))
		{
			return true;
		}

		if (value instanceof List)
		{
			return ((List<?>) value).stream().allMatch(ChatController::isScalarValue);
		}

		return false;
	}

	private static boolean isScalarValue(Object value)
	{
		return value == null || value instanceof String || value instanceof Number || value instanceof Boolean;
	}

	@GetMapping("/get")
	public ResponseEntity<Map<String, Object>> get(
		@RequestParam String player,
		@RequestParam String key
	)
	{
		var value = cache.getIfPresent(new CacheKey(player, key));
		if (value == null)
		{
			value = chatService.get(player, key);
			if (value != null)
			{
				cache.put(new CacheKey(player, key), value);
			}
		}

		if (value == null)
		{
			return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.build();
		}

		return ResponseEntity.ok()
			.cacheControl(CacheControl.maxAge(cacheTtl, TimeUnit.SECONDS).cachePublic())
			.body(value);
	}
}
