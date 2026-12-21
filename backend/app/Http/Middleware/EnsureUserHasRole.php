<?php

namespace App\Http\Middleware;

use App\Domains\Users\Support\StaffAccess;
use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

class EnsureUserHasRole
{
    public function handle(Request $request, Closure $next, string ...$roles): Response
    {
        $user = $request->user();

        if ($user?->role === 'helper' && str_starts_with($request->route()->uri(), 'api/admin/support')) {
            return $next($request);
        }

        if (StaffAccess::enabled()) {
            if (str_starts_with($request->route()->uri(), 'api/admin/')) {
                abort_unless($user && StaffAccess::allowsAdminRoute($user, $request), 403, 'Недостаточно прав.');

                return $next($request);
            }

            $permission = StaffAccess::operationalPermission($request);
            if ($permission !== null) {
                abort_unless($user && StaffAccess::allows($user, $permission), 403, 'Недостаточно прав.');

                return $next($request);
            }

            // Site admin titles do not imply tester/bridge privileges.
            // Their explicit operational roles still work normally.
            $allowed = (StaffAccess::owner($user) && in_array('admin', $roles, true)) || ($user && in_array($user->role, array_diff($roles, ['admin', 'curator']), true));
            abort_unless($allowed, 403, 'Недостаточно прав.');

            return $next($request);
        }

        // Куратор стоит выше всех: проходит везде, где пускают администратора
        $allowed = $user && (in_array($user->role, $roles) || ($user->role === 'curator' && in_array('admin', $roles)));

        if (! $allowed) {
            abort(403, 'Недостаточно прав.');
        }

        return $next($request);
    }
}
