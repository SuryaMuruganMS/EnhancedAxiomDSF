import { Component, inject, signal, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { WorkspaceService, Workspace } from '../services/workspace.service';
import { WorkflowService } from '../services/workflow.service';
import { SpotDirective, MagnetDirective } from '../core/ui';
import { Toaster } from '../core/toast';

/**
 * Start a run.
 *
 * The previous version was a four-step wizard for what is a target plus a
 * paragraph. Everything is on one surface here; the only gate is that both are
 * present.
 */
@Component({
  selector: 'ax-newrun',
  standalone: true,
  imports: [CommonModule, FormsModule, SpotDirective, MagnetDirective],
  template: `
  <div class="pg">
    <div class="head"><div><div class="tag">Start</div><h2>New run</h2></div></div>

    <div class="cols">
      <section class="glass pane" axSpot>
        <div class="tag">Target</div>
        @if (spaces().length) {
          <div class="picks">
            @for (w of spaces(); track w.id) {
              <button class="pick" [class.on]="target() === w.id" (click)="target.set(w.id!)">
                <span class="mono p-id">{{ pad(w.id!) }}</span>
                <span class="p-n">{{ w.projectName }}</span>
                @if (w.techStack) { <span class="p-s mono">{{ w.techStack.split(',')[0].trim() }}</span> }
              </button>
            }
          </div>
        } @else {
          <div class="void">No workspaces — create one first.</div>
        }

        <div class="tag mt">Mode</div>
        <div class="seg2">
          @for (m of modes; track m.v) {
            <button class="seg2-b" [class.on]="mode() === m.v" (click)="mode.set(m.v)">{{ m.k }}</button>
          }
        </div>
      </section>

      <section class="glass pane" axSpot>
        <div class="tag">Requirement</div>
        <textarea class="ta" [(ngModel)]="text" name="r" rows="12"
                  placeholder="Describe what the system must do. Constraints and edge cases here produce better acceptance criteria downstream."></textarea>
        <div class="meta">
          <span class="mono">{{ text.length }} chars</span>
          <button class="btn btn--plasma magnet" axMagnet="7"
                  [disabled]="!ready() || busy()" (click)="start()">
            {{ busy() ? 'Starting…' : 'Run line' }}
          </button>
        </div>
        @if (err()) { <div class="err">{{ err() }}</div> }
      </section>
    </div>
  </div>
  `,
  styles: [`
    .pg { position:relative; z-index:1; }
    .head { margin-bottom:18px; }
    .head h2 { margin-top:5px; }
    .cols { display:grid; gap:10px; grid-template-columns:340px 1fr; align-items:start; }
    @media (max-width:900px){ .cols { grid-template-columns:1fr; } }
    .pane { padding:17px 18px; }
    .mt { display:block; margin-top:18px; }

    .picks { display:flex; flex-direction:column; gap:5px; margin-top:10px; max-height:300px; overflow:auto; }
    .pick { display:flex; align-items:center; gap:10px; padding:10px 11px; border-radius:var(--r-1);
            background:var(--raise); text-align:left; transition:background .18s var(--ease), transform .18s var(--ease); }
    @media (hover: hover) and (pointer: fine) {
      .pick:hover { background:var(--raise-2); transform:translateX(3px); }
    }
    .pick:active { transform:translateX(3px) scale(.98); }
    .pick.on { background:var(--raise-3); box-shadow:inset 2px 0 0 var(--plasma-solid); }
    .p-id { font-size:11px; color:var(--ink-4); }
    .p-n { flex:1; font-size:13.5px; }
    .p-s { font-size:11px; color:var(--ink-4); }

    .seg2 { display:flex; gap:2px; padding:2px; background:var(--sink); border-radius:var(--r-1); margin-top:9px; }
    .seg2-b { flex:1; padding:9px; font-size:13px; border-radius:4px; color:var(--ink-3); }
    .seg2-b.on { background:var(--raise-3); color:var(--ink); }

    .ta { width:100%; margin-top:10px; padding:14px 15px; resize:vertical;
          background:var(--sink); border:1px solid var(--edge); border-radius:var(--r-1);
          color:var(--ink); font-size:14.5px; line-height:1.68; }
    .ta:focus { outline:none; border-color:var(--edge-live); box-shadow:0 0 0 3px rgba(139,92,246,.15); }
    .ta::placeholder { color:var(--ink-4); }
    .meta { display:flex; align-items:center; justify-content:space-between; margin-top:12px; }
    .meta .mono { font-size:12px; color:var(--ink-4); }
    .void { color:var(--ink-4); font-size:12.5px; padding:12px 0; }
    .err { margin-top:10px; padding:10px 12px; border-radius:var(--r-1);
           background:rgba(251,113,133,.1); color:var(--bad); font-size:12.5px; }
  `],
})
export class NewRunPage implements OnInit {
  private wsApi = inject(WorkspaceService);
  private wfApi = inject(WorkflowService);
  private router = inject(Router);
  private toast = inject(Toaster);

  spaces = signal<Workspace[]>([]);
  target = signal<number | null>(null);
  mode = signal('per-story');
  busy = signal(false);
  err = signal('');
  text = '';

  readonly modes = [{ k: 'Per story', v: 'per-story' }, { k: 'Full sequence', v: 'full-sequence' }];
  ready = () => this.target() !== null && this.text.trim().length > 12;

  ngOnInit() {
    this.wsApi.listWorkspaces().subscribe(w => {
      this.spaces.set(w ?? []);
      if (w?.length === 1) this.target.set(w[0].id!);   // one target: pick it
    });
  }

  start() {
    if (!this.ready() || this.busy()) return;
    this.busy.set(true); this.err.set('');
    this.wfApi.startWorkflow({
      workspaceId: this.target()!,
      requirementText: this.text.trim(),
      pipelineMode: this.mode(),
    } as any).subscribe({
      next: () => {
        this.busy.set(false);
        this.toast.run('Line started', `workspace ${this.target()} \u00b7 ${this.mode()}`);
        this.router.navigate(['/workspaces', this.target()]);
      },
      error: e => {
        this.busy.set(false);
        const m = e?.error?.message ?? 'Could not start the run.';
        this.err.set(m);
        this.toast.bad('Could not start the run', m);
      },
    });
  }

  pad(n: number) { return String(n).padStart(2, '0'); }
}
