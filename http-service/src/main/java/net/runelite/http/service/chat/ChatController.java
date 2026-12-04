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
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import net.runelite.http.api.RuneLiteAPI;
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
