<?php

namespace App\Domains\Moderation\Controllers;

use App\Domains\Moderation\Services\ProjectReportService;
use App\Domains\Users\Support\StaffAccess;
use Dompdf\Dompdf;
use Dompdf\Options;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Cache;
use Illuminate\Validation\Rule;
use Symfony\Component\HttpFoundation\Response;

final class ProjectReportController
{
    public function index(Request $request, ProjectReportService $service): JsonResponse
    {
        $period = $this->period($request);
        $report = Cache::remember("admin:project-analytics:{$period}", 60, fn () => $service->generate($period));

        return response()->json($report, headers: ['Cache-Control' => 'private, no-store']);
    }

    public function pdf(Request $request, ProjectReportService $service): Response
    {
        $period = $this->period($request);
        $report = $service->generate($period, fullTests: true);

        return response($this->renderPdf($report), 200, [
            'Content-Type' => 'application/pdf',
            'Content-Disposition' => 'attachment; filename="apex-report-'.$period.'-'.$report['period']['to'].'.pdf"',
            'Cache-Control' => 'private, no-store',
        ]);
    }

    public function renderPdf(array $report): string
    {
        $pdf = new Dompdf(new Options([
            'defaultFont' => 'DejaVu Sans',
            'isRemoteEnabled' => false,
            'isPhpEnabled' => false,
            'isJavascriptEnabled' => false,
            'isFontSubsettingEnabled' => true,
            'fontCache' => storage_path('framework/cache'),
        ]));
        $pdf->setPaper('A4');
        $pdf->loadHtml(view('reports.project', [
            'report' => $report,
            'methods' => ProjectReportService::METHODS,
            'modes' => ProjectReportService::MODES,
            'statuses' => ProjectReportService::STATUSES,
        ])->render(), 'UTF-8');
        $pdf->render();
        $canvas = $pdf->getCanvas();
        $canvas->page_text(485, 813, '{PAGE_NUM} / {PAGE_COUNT}', $pdf->getFontMetrics()->getFont('DejaVu Sans'), 8, [.32, .33, .39]);

        return $pdf->output();
    }

    private function period(Request $request): string
    {
        abort_unless(StaffAccess::allows($request->user(), 'project-analytics'), 403);

        return $request->validate([
            'period' => ['sometimes', 'required', Rule::in(array_keys(ProjectReportService::PERIODS))],
        ])['period'] ?? 'week';
    }
}
