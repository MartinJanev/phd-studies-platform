package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.model.exceptions.TransitionNotAllowedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;

import java.util.NoSuchElementException;

/**
 * The last resort for what a controller does not catch: a styled {@code error} page with an
 * honest status instead of the Whitelabel 500. The services report "no such id" as
 * {@link IllegalArgumentException} and a refusal as {@link IllegalStateException} or a
 * database error, so those map to 404 and 409.
 *
 * <p>The exception's own text is logged, never shown: it is often a raw PostgreSQL message.
 * A controller's own {@code try/catch} still wins, so friendlier messages are unaffected.
 * {@code AccessDeniedException} is deliberately left to Spring Security (403).
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler({IllegalArgumentException.class, NoSuchElementException.class})
    public ModelAndView notFound(Exception e) {
        return page(HttpStatus.NOT_FOUND, e);
    }

    @ExceptionHandler({IllegalStateException.class, TransitionNotAllowedException.class,
            DataIntegrityViolationException.class, OptimisticLockingFailureException.class})
    public ModelAndView refused(Exception e) {
        return page(HttpStatus.CONFLICT, e);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class,
            BindException.class})
    public ModelAndView badRequest(Exception e) {
        return page(HttpStatus.BAD_REQUEST, e);
    }

    private static ModelAndView page(HttpStatus status, Exception e) {
        log.warn("{} answered as {}", e.getClass().getSimpleName(), status.value(), e);
        ModelAndView mav = new ModelAndView("error", status);
        mav.addObject("status", status.value());
        return mav;
    }
}
