package io.github.doublesemicolon.vrp.api;

import io.github.doublesemicolon.vrp.api.SolveService.BusyException;
import io.github.doublesemicolon.vrp.api.SolveService.InvalidRequestException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP の入口。URL と HTTP の状態コードだけを決め、中身は {@link SolveService} に任せる。
 *
 * <p>エラーは {@code {"error": "理由"}} の形で返す。
 * <ul>
 *   <li>400: 入力が受け付けられない (JSON として読めない、欄が足りない、上限を超えている)
 *   <li>503: 同時に解ける数を超えている
 * </ul>
 */
@RestController
@RequestMapping("/api")
public class SolveController {
    private final SolveService service;

    public SolveController(SolveService service) {
        this.service = service;
    }

    @PostMapping("/solve")
    public SolveResponse solve(@RequestBody SolveRequest request) {
        return service.solve(request);
    }

    @GetMapping("/limits")
    public Limits.View limits() {
        return Limits.view();
    }

    public record ErrorBody(String error) {}

    @ExceptionHandler(InvalidRequestException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorBody invalid(InvalidRequestException e) {
        return new ErrorBody(e.getMessage());
    }

    /** JSON として読めない、知らないキーがある、型が違う (整数の欄に 3.7 や "3" など)。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorBody unreadable(HttpMessageNotReadableException e) {
        // Jackson の説明の 1 行目だけを返す (2 行目以降は入力のどこかを示す内部向けの情報)
        String detail = String.valueOf(e.getMostSpecificCause().getMessage()).lines().findFirst().orElse("");
        return new ErrorBody("リクエストの JSON を読めない: " + detail);
    }

    @ExceptionHandler(BusyException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ErrorBody busy(BusyException e) {
        return new ErrorBody(e.getMessage());
    }
}
